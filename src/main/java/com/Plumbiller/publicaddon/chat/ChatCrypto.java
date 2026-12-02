package com.Plumbiller.publicaddon.chat;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Cryptographic primitives for PlumbillerChat:
 * - Mouse-entropy-seeded RSA keypair generation
 * - Hybrid RSA-OAEP (SHA-256) + AES-256-GCM message encryption
 * - SHA256withRSA signatures for message authenticity and Worker API auth
 */
public final class ChatCrypto {
    private static final String RSA_OAEP_TRANSFORM = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";
    private static final OAEPParameterSpec OAEP_SHA256_SPEC = new OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT
    );
    private static final String AES_GCM_TRANSFORM = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_IV_BYTES = 12;

    private ChatCrypto() {
    }

    /**
     * Collects cursor movement entropy and mixes it with SecureRandom for RSA key generation.
     */
    public static final class EntropyCollector {
        private final MessageDigest mixer;
        private final SecureRandom fallbackRandom = new SecureRandom();
        private int sampleCount = 0;

        public EntropyCollector() {
            try {
                mixer = MessageDigest.getInstance("SHA-256");
                byte[] initial = new byte[32];
                fallbackRandom.nextBytes(initial);
                mixer.update(initial);
                mixer.update(ByteBuffer.allocate(8).putLong(System.nanoTime()).array());
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 unavailable", e);
            }
        }

        public synchronized void addMouseSample(double x, double y, double dx, double dy) {
            ByteBuffer buf = ByteBuffer.allocate(40);
            buf.putDouble(x);
            buf.putDouble(y);
            buf.putDouble(dx);
            buf.putDouble(dy);
            buf.putLong(System.nanoTime());
            mixer.update(buf.array());
            sampleCount++;
        }

        public synchronized int getSampleCount() {
            return sampleCount;
        }

        public synchronized SecureRandom buildSeededRandom() {
            byte[] osRandom = new byte[32];
            fallbackRandom.nextBytes(osRandom);
            mixer.update(osRandom);
            byte[] seed = mixer.digest();

            try {
                SecureRandom sr = SecureRandom.getInstance("SHA1PRNG");
                sr.setSeed(seed);
                // Re-mix OS entropy as well
                byte[] extra = new byte[32];
                fallbackRandom.nextBytes(extra);
                sr.setSeed(extra);
                return sr;
            } catch (NoSuchAlgorithmException e) {
                fallbackRandom.setSeed(seed);
                return fallbackRandom;
            }
        }
    }

    public static KeyPair generateRsaKeyPair(int keyBits, SecureRandom random) throws GeneralSecurityException {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(keyBits, random);
        return kpg.generateKeyPair();
    }

    public static String encodePublicKey(PublicKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    public static String encodePrivateKey(PrivateKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    public static PublicKey decodePublicKey(String base64) throws GeneralSecurityException {
        byte[] bytes = Base64.getDecoder().decode(base64);
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(bytes));
    }

    public static PrivateKey decodePrivateKey(String base64) throws GeneralSecurityException {
        byte[] bytes = Base64.getDecoder().decode(base64);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(bytes));
    }

    public static String fingerprint(String publicKeyBase64) {
        try {
            byte[] bytes = Base64.getDecoder().decode(publicKeyBase64);
            return sha256Hex(bytes).substring(0, 16);
        } catch (Exception e) {
            return "invalid";
        }
    }

    public static String formatSafetyNumber(String hex16) {
        if (hex16 == null || hex16.length() < 16) return hex16 == null ? "" : hex16;
        return (hex16.substring(0, 4) + "-" + hex16.substring(4, 8) + "-"
                + hex16.substring(8, 12) + "-" + hex16.substring(12, 16)).toUpperCase();
    }

    public static String sha256Hex(String text) {
        return sha256Hex((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static String signString(String data, PrivateKey privateKey) throws GeneralSecurityException {
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(privateKey);
        sig.update(data.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(sig.sign());
    }

    public static boolean verifySignature(String data, String signatureBase64, PublicKey publicKey) {
        try {
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initVerify(publicKey);
            sig.update(data.getBytes(StandardCharsets.UTF_8));
            return sig.verify(Base64.getDecoder().decode(signatureBase64));
        } catch (Exception e) {
            return false;
        }
    }

    public static String signHttpRequest(String method, String pathWithQuery, String body,
                                         String timestamp, String nonce, PrivateKey privateKey)
            throws GeneralSecurityException {
        String bodyHash = sha256Hex(body == null ? "" : body);
        String canonical = method.toUpperCase() + "|" + pathWithQuery + "|" + timestamp + "|" + nonce + "|" + bodyHash;
        return signString(canonical, privateKey);
    }

    public static final class EncryptedPayload {
        public String encryptedKey;
        public String iv;
        public String ciphertext;
        public String signature;
    }

    public static EncryptedPayload encryptMessage(
            String chatType,
            String chatId,
            String senderLower,
            String recipientLower,
            long timestamp,
            String plaintextJson,
            PublicKey recipientPublicKey,
            PrivateKey senderPrivateKey
    ) throws GeneralSecurityException {
        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256);
        SecretKey aesKey = kg.generateKey();

        byte[] ivBytes = new byte[GCM_IV_BYTES];
        new SecureRandom().nextBytes(ivBytes);

        Cipher aes = Cipher.getInstance(AES_GCM_TRANSFORM);
        aes.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, ivBytes));
        byte[] cipherBytes = aes.doFinal(plaintextJson.getBytes(StandardCharsets.UTF_8));

        Cipher rsa = Cipher.getInstance(RSA_OAEP_TRANSFORM);
        rsa.init(Cipher.ENCRYPT_MODE, recipientPublicKey, OAEP_SHA256_SPEC);
        byte[] wrappedKey = rsa.doFinal(aesKey.getEncoded());

        EncryptedPayload out = new EncryptedPayload();
        out.encryptedKey = Base64.getEncoder().encodeToString(wrappedKey);
        out.iv = Base64.getEncoder().encodeToString(ivBytes);
        out.ciphertext = Base64.getEncoder().encodeToString(cipherBytes);

        String canonical = buildMessageSignCanonical(chatType, chatId, senderLower, recipientLower,
                out.encryptedKey, out.iv, out.ciphertext, timestamp);
        out.signature = signString(canonical, senderPrivateKey);
        return out;
    }

    public static String decryptMessage(
            String chatType,
            String chatId,
            String senderLower,
            String recipientLower,
            long timestamp,
            String encryptedKeyB64,
            String ivB64,
            String ciphertextB64,
            String signatureB64,
            PrivateKey myPrivateKey,
            PublicKey senderPublicKey
    ) throws GeneralSecurityException {
        if (senderPublicKey != null) {
            String canonical = buildMessageSignCanonical(chatType, chatId, senderLower, recipientLower,
                    encryptedKeyB64, ivB64, ciphertextB64, timestamp);
            if (!verifySignature(canonical, signatureB64, senderPublicKey)) {
                throw new SecurityException("Invalid RSA message signature from " + senderLower);
            }
        }

        byte[] wrappedKey = Base64.getDecoder().decode(encryptedKeyB64);
        Cipher rsa = Cipher.getInstance(RSA_OAEP_TRANSFORM);
        rsa.init(Cipher.DECRYPT_MODE, myPrivateKey, OAEP_SHA256_SPEC);
        byte[] aesBytes = rsa.doFinal(wrappedKey);
        SecretKey aesKey = new SecretKeySpec(aesBytes, "AES");

        byte[] ivBytes = Base64.getDecoder().decode(ivB64);
        byte[] cipherBytes = Base64.getDecoder().decode(ciphertextB64);
        Cipher aes = Cipher.getInstance(AES_GCM_TRANSFORM);
        aes.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, ivBytes));
        byte[] plainBytes = aes.doFinal(cipherBytes);
        return new String(plainBytes, StandardCharsets.UTF_8);
    }

    private static String buildMessageSignCanonical(
            String chatType,
            String chatId,
            String senderLower,
            String recipientLower,
            String encryptedKeyB64,
            String ivB64,
            String ciphertextB64,
            long timestamp
    ) {
        return chatType + "|" + chatId + "|" + senderLower + "|" + recipientLower + "|"
                + encryptedKeyB64 + "|" + ivB64 + "|" + ciphertextB64 + "|" + timestamp;
    }
}
