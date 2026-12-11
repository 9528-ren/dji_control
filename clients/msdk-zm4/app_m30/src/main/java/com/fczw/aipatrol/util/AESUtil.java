package com.fczw.aipatrol.util;

import com.tencent.mars.xlog.Log;

import java.nio.charset.StandardCharsets;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class AESUtil {
    private static String AES_SECRET_KEY = "";
    //    private static String API_SECRET_KEY = "9c7695a0635e80a9ed1e8c13428fffd7";
    //    private static final String AES_IV = "1d0e20f47a2c726f";
    private static String AES_IV = "";

    public static byte[] encode(byte[] raw, boolean api) {
        Cipher cipher = null;
        try {
            if (api) {
                AES_SECRET_KEY = "9c7695a0635e80a9ed1e8c13428fffd7";
                AES_IV = AES_SECRET_KEY.substring(0, 16);
            } else {
                AES_SECRET_KEY = "74c449e20d5d788b07c90a0eabd32816";
                AES_IV = "1d0e20f47a2c726f";
            }
            SecretKeySpec keySpec = new SecretKeySpec(AES_SECRET_KEY.getBytes(StandardCharsets.UTF_8), "AES");
            IvParameterSpec ivSpec = new IvParameterSpec(AES_IV.getBytes(StandardCharsets.UTF_8));

            cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec);
            return cipher.doFinal(raw);
//        } catch (NoSuchAlgorithmException e) {
//            throw new RuntimeException(e);
//        } catch (NoSuchPaddingException e) {
//            throw new RuntimeException(e);
//        } catch (InvalidAlgorithmParameterException e) {
//            throw new RuntimeException(e);
//        } catch (IllegalBlockSizeException e) {
//            throw new RuntimeException(e);
//        } catch (BadPaddingException e) {
//            throw new RuntimeException(e);
//        } catch (InvalidKeyException e) {
//            throw new RuntimeException(e);
        } catch (Exception e) {
            Log.printErrStackTrace("HTTP_D|encode", e, " encode fail");
        }
        return "EncodeError".getBytes();
    }


    public static byte[] decode(byte[] raw, boolean api) {
        Cipher cipher = null;
        try {
            if (api) {
                AES_SECRET_KEY = "9c7695a0635e80a9ed1e8c13428fffd7";
                AES_IV = AES_SECRET_KEY.substring(0, 16);
            } else {
                AES_SECRET_KEY = "74c449e20d5d788b07c90a0eabd32816";
                AES_IV = "1d0e20f47a2c726f";
            }
            String AES_IV = AES_SECRET_KEY.substring(0, 16);
            SecretKeySpec keySpec = new SecretKeySpec(AES_SECRET_KEY.getBytes(StandardCharsets.UTF_8), "AES");
            IvParameterSpec ivSpec = new IvParameterSpec(AES_IV.getBytes(StandardCharsets.UTF_8));

            cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec);
            return cipher.doFinal(raw);
//        } catch (NoSuchAlgorithmException e) {
//            throw new RuntimeException(e);
//        } catch (NoSuchPaddingException e) {
//            throw new RuntimeException(e);
//        } catch (InvalidAlgorithmParameterException e) {
//            throw new RuntimeException(e);
//        } catch (IllegalBlockSizeException e) {
//            throw new RuntimeException(e);
//        } catch (BadPaddingException e) {
//            throw new RuntimeException(e);
//        } catch (InvalidKeyException e) {
//            throw new RuntimeException(e);
        } catch (Exception e) {
            Log.printErrStackTrace("HTTP_D|decode", e, " decode fail");
        }
        return "DecodeError".getBytes();
    }

}
