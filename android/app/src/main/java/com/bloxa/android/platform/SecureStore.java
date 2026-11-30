package com.bloxa.android.platform;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Session storage called FROM C++ (KeystoreSessionStore). The serialized session is encrypted with an
 * AES-256-GCM key that lives in the Android Keystore (hardware-backed where available) and never leaves it.
 * File: noBackupFilesDir/session.bin = [12-byte IV][ciphertext+tag]. Excluded from backups.
 */
public final class SecureStore {
    private static final String KEY_ALIAS = "bloxa_session_v1";
    private static File file;

    private SecureStore() {}

    public static void init(Context ctx) { file = new File(ctx.getNoBackupFilesDir(), "session.bin"); }

    public static synchronized byte[] load() {
        if (file == null || !file.isFile()) return null;
        try {
            ByteBuffer buf = ByteBuffer.wrap(Files.readAllBytes(file.toPath()));
            byte[] iv = new byte[12];
            buf.get(iv);
            byte[] ct = new byte[buf.remaining()];
            buf.get(ct);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return c.doFinal(ct);
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            clear(); // tampered, or key invalidated (e.g. device credential change): require sign-in
            return null;
        }
    }

    public static synchronized void save(byte[] plain) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(plain);
            File tmp = new File(file.getParentFile(), "session.bin.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(iv);
                out.write(ct);
                out.getFD().sync();
            }
            if (!tmp.renameTo(file)) throw new IOException("rename failed");
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Could not persist session", e);
        }
    }

    public static synchronized void clear() {
        if (file != null && file.exists() && !file.delete()) file.deleteOnExit();
    }

    private static SecretKey key() throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }
}
