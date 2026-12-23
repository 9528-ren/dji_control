package com.airia.drone.videopro;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.Build;

import com.airia.drone.application.App;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.tencent.mars.xlog.Log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import airia.airiaship.cn.RtmpApi;

public class AudioEncodeManager {
    private static final AudioEncodeManager instance = new AudioEncodeManager();

    // 调整此值以控制放大倍数
    private static final float AMPLIFICATION_FACTOR = 4.0f;

    private static final int AUDIO_RECORD_SOURCE = MediaRecorder.AudioSource.MIC;

    // 采样率需要由44100修改为8000，是由于服务器的限定，录音和编码时的采样率需要与推流的采样率设置一致，否则将推流发送失败
    private static final int AUDIO_RECORD_SAMPLE_RATE = 8000;//44100

    private static final int AUDIO_ENCODE_BIT_RATE = 16000; //32000
    private static final int AUDIO_RECORD_CHANNEL = AudioFormat.CHANNEL_IN_MONO;
    private static final int AUDIO_RECORD_FORMAT = AudioFormat.ENCODING_PCM_16BIT;

    private static final int CODEC_PROFILE = MediaCodecInfo.CodecProfileLevel.AACObjectLC;

    private AudioEncodeManager() {
    }

    public static AudioEncodeManager getInstance() {
        return instance;
    }

    private static final String TAG = "Patrol@AudioEncodeManager";
    private MediaCodec mAudioEncoder;
    private AudioRecord mAudioRecorder;

    private MediaCodec.BufferInfo mAudioEncodeBufferInfo;
    private ByteBuffer[] encodeInputBuffers;
    private ByteBuffer[] encodeOutputBuffers;
    private ArrayBlockingQueue<byte[]> queue;
    private byte[] mBuffer;
    private long start;
    private long end;
    private int rtmpHandle = -1;
    private NoiseSuppressor noiseSuppressor;
    public AtomicBoolean isRunning = new AtomicBoolean(false);

    private long mStartTime;
    private AcousticEchoCanceler acousticEchoCanceler;

    public void startAudio(int rtmpHandle) {
        this.rtmpHandle = rtmpHandle;
        if (isRunning.compareAndSet(false, true)) {
            gainAudioFocus();
            RtmpApi.getInstance().SetOnAudio(rtmpHandle);
            initAudioRecord();
            initAudioEncoder();
            mStartTime = System.nanoTime() / 1000000;
            startRecorder();
            encodePCM();
        }
    }

    private void initAudioRecord() {
        queue = new ArrayBlockingQueue<>(3);
        int minBufferSize = AudioRecord.getMinBufferSize(AUDIO_RECORD_SAMPLE_RATE, AUDIO_RECORD_CHANNEL, AUDIO_RECORD_FORMAT);
        mBuffer = new byte[minBufferSize];
        mAudioRecorder = new AudioRecord(AUDIO_RECORD_SOURCE, AUDIO_RECORD_SAMPLE_RATE, AUDIO_RECORD_CHANNEL, AUDIO_RECORD_FORMAT, minBufferSize);
    }

    /**
     * 初始化编码器
     */
    private void initAudioEncoder() {
        try {
            mAudioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            int ach = (AUDIO_RECORD_CHANNEL == AudioFormat.CHANNEL_IN_STEREO) ? 2 : 1;
            MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, AUDIO_RECORD_SAMPLE_RATE, ach);
            format.setInteger(MediaFormat.KEY_AAC_PROFILE, CODEC_PROFILE);
            format.setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_ENCODE_BIT_RATE);//比特率
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 0);
            mAudioEncoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        } catch (IOException e) {
            e.printStackTrace();
        }

        if (mAudioEncoder == null) {
            Log.e(TAG, "create mediaEncode failed");
            return;
        }

        mAudioEncoder.start(); // 启动MediaCodec,等待传入数据
        encodeInputBuffers = mAudioEncoder.getInputBuffers(); //上面介绍的输入和输出Buffer队列
        encodeOutputBuffers = mAudioEncoder.getOutputBuffers();
        mAudioEncodeBufferInfo = new MediaCodec.BufferInfo();
    }

    /**
     * 开启录像线程：获取音频数据
     */
    private void startRecorder() {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    // 尝试启用噪音抑制器，不是所有设备都支持
                    /*noiseSuppressor = NoiseSuppressor.create(mAudioRecorder.getAudioSessionId());
                    if (noiseSuppressor != null) {
                        noiseSuppressor.setEnabled(true);
                        Log.i(TAG, "noiseSuppressor getEnabled:" + noiseSuppressor.getEnabled());
                    }*/
                    Log.i(TAG, "isAvailable:" + AcousticEchoCanceler.isAvailable());
                    //设备是否支持回声消除
                    /*if (AcousticEchoCanceler.isAvailable()) {
                        acousticEchoCanceler = AcousticEchoCanceler.create(mAudioRecorder.getAudioSessionId());
                        acousticEchoCanceler.setEnabled(true);
                        Log.i(TAG, "acousticEchoCanceler getEnabled:" + acousticEchoCanceler.getEnabled());
                    }*/

                    mAudioRecorder.startRecording();

                    start = System.currentTimeMillis();

                    while (isRunning.get()) {
                        int read = mAudioRecorder.read(mBuffer, 0, mBuffer.length);
                        if (read > 0) {
                            amplifyAudio(mBuffer, read);
                            byte[] audio = new byte[read];
                            System.arraycopy(mBuffer, 0, audio, 0, read);
                            putPCMData(audio); // PCM数据放入队列，等待编码
                            /*processAudioData(mBuffer, read);*/
                        }
                    }
                } catch (RuntimeException e) {
                    e.printStackTrace();
                } finally {
                    if (mAudioRecorder != null) {
                        mAudioRecorder.release();
                        mAudioRecorder = null;
                    }
                }
            }
        });
    }

    /**
     * 将音频数据进行线性缩放，以实现音量放大
     */
    private void amplifyAudio(byte[] audioData, int bytesRead) {
        for (int i = 0; i < bytesRead / 2; i++) {
            short sample = (short) ((audioData[2 * i] & 0xFF) | (audioData[2 * i + 1] << 8));
            sample = (short) (sample * AMPLIFICATION_FACTOR);
            audioData[2 * i] = (byte) (sample & 0xFF);
            audioData[2 * i + 1] = (byte) ((sample >> 8) & 0xFF);
        }
    }

    //处理音频数据
    private void processAudioData(byte[] data, int read) {
        // 将音频数据转换为16位整数
        short[] shorts = new short[data.length / 2];
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts);

        // 过滤噪声
        short[] filteredData = removeNoise(shorts);

        // 将过滤后的音频数据转换回字节数组
        ByteBuffer buffer = ByteBuffer.allocate(filteredData.length * 2);
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        buffer.asShortBuffer().put(filteredData);
        byte[] filteredBytes = buffer.array();
        byte[] audio = new byte[read];
        System.arraycopy(filteredBytes, 0, audio, 0, read);
        putPCMData(audio); // PCM数据放入队列，等待编码
    }

    private short[] removeNoise(short[] data) {
        short[] result = new short[data.length];
        int windowSize = 5; // 窗口大小，可以根据需要调整
        for (int i = 0; i < data.length; i++) {
            int start = Math.max(0, i - windowSize);
            int end = Math.min(data.length, i + windowSize);
            short[] window = Arrays.copyOfRange(data, start, end);
            Arrays.sort(window);
            result[i] = window[window.length / 2];
        }
        return result;
    }

    /**
     * 将PCM数据存入队列
     *
     * @param pcmChunk PCM数据块
     */
    private void putPCMData(byte[] pcmChunk) {
        //Log.e(TAG, "putPCMData");
        try {
            queue.put(pcmChunk);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    /**
     * 开启编码线程：编码PCM
     */
    private void encodePCM() {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                int inputIndex;
                ByteBuffer inputBuffer;
                int outputIndex;
                ByteBuffer outputBuffer;
                byte[] chunkAudio;
                int outBitSize;
                int outPacketSize;
                byte[] chunkPCM;

                while (isRunning.get() || !queue.isEmpty()) {
                    try {
                        chunkPCM = getPCMData();//获取解码器所在线程输出的数据 代码后边会贴上
                        if (chunkPCM == null) {
                            continue;
                        }
                        inputIndex = mAudioEncoder.dequeueInputBuffer(-1);//同解码器
                        if (inputIndex >= 0) {
                            inputBuffer = encodeInputBuffers[inputIndex];//同解码器
                            inputBuffer.clear();//同解码器
                            inputBuffer.limit(chunkPCM.length);
                            inputBuffer.put(chunkPCM);//PCM数据填充给inputBuffer
                            mAudioEncoder.queueInputBuffer(inputIndex, 0, chunkPCM.length, System.nanoTime() / 1000000 - mStartTime, 0);//通知编码器 编码
                        }

                        outputIndex = mAudioEncoder.dequeueOutputBuffer(mAudioEncodeBufferInfo, 10000);
                        while (outputIndex >= 0) {
                            outBitSize = mAudioEncodeBufferInfo.size;
                            outPacketSize = outBitSize + 7;//7为ADTS头部的大小
                            outputBuffer = encodeOutputBuffers[outputIndex];//拿到输出Buffer
                            outputBuffer.position(mAudioEncodeBufferInfo.offset);
                            outputBuffer.limit(mAudioEncodeBufferInfo.offset + outBitSize);

                            chunkAudio = new byte[outPacketSize];
                            addADTStoPacket(chunkAudio, outPacketSize);
                            outputBuffer.duplicate().get(chunkAudio, 7, outBitSize);
                            RtmpApi.getInstance().SendData(rtmpHandle, chunkAudio, chunkAudio.length, 6, 0, 0, 25);
                            mAudioEncoder.releaseOutputBuffer(outputIndex, false);
                            outputIndex = mAudioEncoder.dequeueOutputBuffer(mAudioEncodeBufferInfo, 10000);
                        }
                    } catch (Exception exception) {
                        Log.printErrStackTrace(TAG, exception, "encodePCM");
                    }
                }
            }
        });
    }

    public void stopRecorder() {
        if (isRunning.compareAndSet(true, false)) {
            if (mAudioRecorder != null) {
                mAudioRecorder.stop();
                if (noiseSuppressor != null) {
                    noiseSuppressor.setEnabled(false);
                    noiseSuppressor.release();
                    noiseSuppressor = null;
                }
                if (acousticEchoCanceler != null) {
                    acousticEchoCanceler.setEnabled(false);
                    acousticEchoCanceler.release();
                    acousticEchoCanceler = null;
                }
                mAudioRecorder.release();
                mAudioRecorder = null;
            }

            if (mAudioEncoder != null) {
                mAudioEncoder.stop();
                mAudioEncoder.release();
                mAudioEncoder = null;
            }
            end = System.currentTimeMillis();
            final int second = (int) ((end - start) / 1000);
            Log.i(TAG, "录音时间为" + second + "秒");
        }
    }

    /**
     * 在Container中队列取出PCM数据
     *
     * @return PCM数据块
     */
    private byte[] getPCMData() {
        try {
            if (queue.isEmpty()) {
                return null;
            }
            return queue.take();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        return null;
    }

    /**
     * 添加ADTS头
     *
     * @param packet
     * @param packetLen
     */
    private void addADTStoPacket(byte[] packet, int packetLen) {
        int profile = CODEC_PROFILE; // AAC LC
        int freqIdx = mapSampleRate2FreqId();
        int chanCfg = (AUDIO_RECORD_CHANNEL == AudioFormat.CHANNEL_IN_STEREO ? 2 : 1); // CPE

        packet[0] = (byte) 0xFF;
        packet[1] = (byte) 0xF1;
        packet[2] = (byte) (((profile - 1) << 6) + (freqIdx << 2) + (chanCfg >> 2));
        packet[3] = (byte) (((chanCfg & 3) << 6) + (packetLen >> 11));
        packet[4] = (byte) ((packetLen & 0x7FF) >> 3);
        packet[5] = (byte) (((packetLen & 7) << 5) + 0x1F);
        packet[6] = (byte) 0xFC;
    }

    private byte mapSampleRate2FreqId() {
        switch (AUDIO_RECORD_SAMPLE_RATE) {
            case 96000:
                return 0x00;
            case 88200:
                return 0x01;
            case 64000:
                return 0x02;
            case 48000:
                return 0x03;
            case 44100:
                return 0x04;
            case 32000:
                return 0x05;
            case 24000:
                return 0x06;
            case 22050:
                return 0x07;
            case 16000:
                return 0x08;
            case 12000:
                return 0x09;
            case 11025:
                return 0x0A;
            case 8000:
                return 0x0B;
            case 7350:
                return 0x0C;
            default:
                throw new RuntimeException("invalid audio record sample rate: " + AUDIO_RECORD_SAMPLE_RATE);
        }
    }

    private int gainAudioFocus() {
        AudioManager audioManager = (AudioManager) App.getInstance().getApplication().getSystemService(Context.AUDIO_SERVICE);

        // 设置音频焦点监听器
        AudioManager.OnAudioFocusChangeListener audioFocusChangeListener =
                focusChange -> {
                    switch (focusChange) {
                        case AudioManager.AUDIOFOCUS_GAIN:
                            Log.i(TAG, "audio focus: gain");
                            // 获得音频焦点，可以继续录制或播放
                            // todo 恢复录制
                            break;

                        case AudioManager.AUDIOFOCUS_LOSS:
                            // 失去音频焦点，停止录制或播放
                            Log.i(TAG, "audio focus: loss");
                            // todo 停止录制
                            break;

                        case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                        case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                            // 暂时失去音频焦点，暂停录制或播放
                            // todo 暂停录制
                            Log.i(TAG, "audio focus: temp loss");
                            break;
                    }
                };

        // 请求音频焦点
        int result;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioAttributes playbackAttributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();

            AudioFocusRequest focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(playbackAttributes)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(audioFocusChangeListener)
                    .build();

            result = audioManager.requestAudioFocus(focusRequest);
        } else {
            result = audioManager.requestAudioFocus(
                    audioFocusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
            );
        }

        return result;
    }

}
