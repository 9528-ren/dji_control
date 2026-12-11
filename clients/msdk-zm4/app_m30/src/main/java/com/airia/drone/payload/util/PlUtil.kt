package com.airia.drone.payload.util;

import java.nio.ByteBuffer
import java.nio.charset.Charset
import com.airia.drone.BuildConfig
import android.text.TextUtils

public class PlUtil {
    companion object {

        @JvmStatic
        fun keepXiaoshuLength(pos: Double, length: Int): Double {
            val scale = Math.pow(10.0, length.toDouble())
            return Math.round(pos * scale) / scale;
        }

        @JvmStatic
        fun checkVersionConsistency(plVersion: String?, algorithmVersion: String?): Boolean {
            if (TextUtils.isEmpty(plVersion) || TextUtils.isEmpty(algorithmVersion)) {
                return false
            }
            // 获取 app版本名称
            val appVersion = BuildConfig.VERSION_NAME;
            val index = appVersion.indexOf("_");
            if (index > 0) {
                val primaryVersion = appVersion.substring(0, index + 1);
    
                return plVersion!!.startsWith(primaryVersion) && algorithmVersion!!.startsWith(primaryVersion);
            }
            return false;
        }

        @JvmStatic
        fun toDotFormat(collection: Collection<String>): String {
            return collection.joinToString(",")
        }

        @JvmStatic
        fun end(stringBytes: ByteArray): ByteArray {
            val nullTerminatedBytes = ByteArray(stringBytes.size + 1)
            System.arraycopy(stringBytes, 0, nullTerminatedBytes, 0, stringBytes.size)
            nullTerminatedBytes[stringBytes.size] = 0
            return nullTerminatedBytes
        }

        /**
         * Converts a short value to a byte array.
         *
         * @param value The short value to convert.
         * @return A byte array representing the short value.
         */
        @JvmStatic
        fun shortToBytes(value: Short): ByteArray {
            return byteArrayOf(
                ((value.toInt() shr 8) and 0xFF).toByte(),
                (value.toInt() and 0xFF).toByte()
            )
        }

        @JvmStatic
        fun intToByteArray(n: Int): ByteArray {
            return ByteBuffer.allocate(Integer.SIZE / java.lang.Byte.SIZE).putInt(n).array()
        }

        @JvmStatic
        fun getString(bytes: ByteArray, charsetName: String): String {
            return String(bytes, Charset.forName(charsetName))
        }

        @JvmStatic
        fun binaryBytesToInt(bytes: ByteArray): Int {
            var bytes = bytes
            bytes = reverseByteArray(bytes)
            var decimalValue = 0
            for (i in bytes) {
                decimalValue = decimalValue shl 8 or (i.toInt() and 0xFF)
            }
            return decimalValue
        }

        //字符串以AB切割，并且保留AB
        @JvmStatic
        fun splitStringPreserveDelimiter(input: String, delimiter: String): Array<String> {
            val regex = "(?=$delimiter)"
            return input.split(regex.toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray()
        }

//    fun hexStringToByteArray(hexString: String): ByteArray? {
//        val len = hexString.length
//        val byteArray = ByteArray(len / 2)
//        var i = 0
//        while (i < len) {
//            byteArray[i / 2] = ((((hexString[i].digitToIntOrNull(16)
//                    ?: (-1 shl 4)) + hexString[i + 1].digitToIntOrNull(16)!!)
//                    ?: -1)).toByte()
//            i += 2
//        }
//        return byteArray
//    }

        @JvmStatic
        fun hexStringToByteArray(hexString: String): ByteArray {
            val len = hexString.length
            val byteArray = ByteArray(len / 2)

            for (i in 0 until len step 2) {
                byteArray[i / 2] = ((Character.digit(hexString[i], 16) shl 4) + Character.digit(hexString[i + 1], 16)).toByte()
            }

            return byteArray
        }

        @JvmStatic
        private fun getByteArray(bytes: ByteArray, srcPos: Int, destPos: Int, length: Int): ByteArray? {
            val bytes1 = ByteArray(length)
            System.arraycopy(bytes, srcPos, bytes1, destPos, length)
            return bytes1
        }

        @JvmStatic
        fun binaryBytesToDecimal(bytes: ByteArray): Long {
            var bytes = bytes
            bytes = reverseByteArray(bytes)
            var decimalValue: Long = 0
            for (i in bytes) {
                decimalValue = decimalValue shl 8 or (i.toInt() and 0xFF).toLong()
            }
            return decimalValue
        }

        @JvmStatic
        fun binaryBytesToDecimalNoReverse(bytes: ByteArray): Long {
            var decimalValue: Long = 0
            for (i in bytes) {
                decimalValue = decimalValue shl 8 or (i.toInt() and 0xFF).toLong()
            }
            return decimalValue
        }

        @JvmStatic
        fun bytesToHexString(bytes: ByteArray): String {
            var bytes = bytes
            bytes = reverseByteArray(bytes)
            val hexStringBuilder = java.lang.StringBuilder()
            for (b in bytes) {
                hexStringBuilder.append(String.format("%02X", b))
            }
            return hexStringBuilder.toString()
        }

        @JvmStatic
        fun byteToBinaryString(byte: Byte): String {
            return Integer.toBinaryString(byte.toInt() and 0xFF).padStart(8, '0')
        }

        @JvmStatic
        fun bytesToHexStringNoReverse(bytes: ByteArray): String {
            val hexStringBuilder = java.lang.StringBuilder()
            for (b in bytes) {
                hexStringBuilder.append(String.format("%02X", b))
            }
            return hexStringBuilder.toString()
        }

        // 倒转字节数组的方法
        @JvmStatic
        fun reverseByteArray(array: ByteArray): ByteArray {
            val length = array.size
            val reversedArray = ByteArray(length)
            for (i in 0 until length) {
                reversedArray[i] = array[length - 1 - i]
            }
            return reversedArray
        }
    }
}
