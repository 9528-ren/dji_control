package org.udta.fieldvision;

import android.os.SystemClock;
import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Save the original RC camera bitstream and one timestamp record per encoded frame. */
final class CameraRecording {
    private final File directory;
    private final ArrayBlockingQueue<Sample> queue = new ArrayBlockingQueue<>(60);
    private final Thread worker;
    private volatile boolean accepting = true;
    private volatile String failure;
    private volatile long frames;

    CameraRecording(File directory) throws IOException {
        if (!directory.mkdir()) throw new IOException("无法创建录像目录");
        this.directory = directory;
        worker = new Thread(this::write, "udta-camera-recording");
        worker.start();
    }

    private static final class Sample {
        final byte[] data;
        final long pts, elapsed, time;
        final String codec, lens;
        final int width, height, fps;
        final boolean key;
        Sample(byte[] data, long pts, String codec, String lens, int width, int height, int fps, boolean key) {
            this.data = data;
            this.pts = pts;
            this.elapsed = SystemClock.elapsedRealtimeNanos();
            this.time = System.currentTimeMillis();
            this.codec = codec;
            this.lens = lens;
            this.width = width;
            this.height = height;
            this.fps = fps;
            this.key = key;
        }
    }

    void receive(byte[] data, int offset, int length, long pts, String codec, String lens,
                 int width, int height, int fps, boolean key) {
        if (!accepting || offset < 0 || length <= 0 || offset > data.length - length) return;
        if (!queue.offer(new Sample(Arrays.copyOfRange(data, offset, offset + length), pts,
                codec, lens, width, height, fps, key))) {
            failure = "录像写入落后，已停止";
            accepting = false;
        }
    }

    String status() {
        if (failure != null) return failure;
        if (!accepting) return "录像已结束 · " + frames + " 帧";
        return frames == 0 ? "等待录像关键帧" : "正在录像 · " + frames + " 帧";
    }

    void stop() { accepting = false; }
    boolean finished() { return !worker.isAlive(); }

    private void event(OutputStream out, JSONObject data) throws IOException {
        out.write((data.toString() + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private void write() {
        OutputStream video = null;
        try (OutputStream index = new BufferedOutputStream(new FileOutputStream(new File(directory, "frames.jsonl")))) {
            Sample format = null;
            int segment = 0;
            long offset = 0;
            long previousPts = -1;
            String videoName = null;
            while (accepting || !queue.isEmpty()) {
                Sample sample = queue.poll(250, TimeUnit.MILLISECONDS);
                if (sample == null) continue;
                boolean newSegment = format == null || !sample.codec.equals(format.codec)
                    || !sample.lens.equals(format.lens) || sample.width != format.width
                    || sample.height != format.height || sample.pts < previousPts;
                if (newSegment) {
                    if (video != null) {
                        video.close();
                        video = null;
                    }
                    format = null;
                    if (!sample.key) continue;
                    videoName = String.format(java.util.Locale.ROOT, "camera-%03d.%s", ++segment,
                        "H265".equals(sample.codec) ? "h265" : "h264");
                    video = new BufferedOutputStream(new FileOutputStream(new File(directory, videoName)));
                    format = sample;
                    offset = 0;
                }
                video.write(sample.data);
                event(index, new JSONObject().put("frame", frames).put("file", videoName)
                    .put("offset", offset).put("bytes", sample.data.length).put("pts_ms", sample.pts)
                    .put("elapsed_ns", sample.elapsed).put("time_ms", sample.time)
                    .put("keyframe", sample.key).put("codec", sample.codec).put("lens", sample.lens)
                    .put("width", sample.width).put("height", sample.height).put("fps", sample.fps));
                offset += sample.data.length;
                previousPts = sample.pts;
                frames++;
                if (sample.key) {
                    index.flush();
                    video.flush();
                }
                if (directory.getUsableSpace() < 64L * 1024 * 1024) {
                    failure = "存储空间不足，录像已停止";
                    break;
                }
            }
            event(index, new JSONObject().put("event", "closed").put("frames", frames)
                .put("error", failure == null ? JSONObject.NULL : failure));
        } catch (Exception problem) {
            failure = "录像写入失败 · " + problem.getClass().getSimpleName();
        } finally {
            accepting = false;
            if (video != null) {
                try { video.close(); }
                catch (IOException error) { failure = "录像关闭失败"; }
            }
        }
    }
}
