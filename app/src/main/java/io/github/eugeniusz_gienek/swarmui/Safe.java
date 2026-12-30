package io.github.eugeniusz_gienek.swarmui;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;

/** Encrypts passwords and prompts with a key that never leaves the phone's key store. */
final class Safe {
    private static final String STORE = "AndroidKeyStore", HOW = "AES/GCM/NoPadding";
    private static final int NONCE = 12;
    private final String name;

    /** @param name of the key. Whatever should be possible to throw away by itself has one of its own */
    Safe(String name) {
        this.name = name;
    }

    /** Throws the key away. Whatever was encrypted with it can't be read by anybody any more, wherever a copy of it may lie. */
    synchronized void forget() {
        try {
            KeyStore store = KeyStore.getInstance(STORE);
            store.load(null);
            store.deleteEntry(name);
        } catch (GeneralSecurityException | IOException e) {
            android.util.Log.w("SwarmUI", "The key store doesn't work", e);
        }
    }

    private Key key() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        Key key = store.getKey(name, null);
        if (key != null) return key;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        generator.init(new KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return generator.generateKey();
    }

    synchronized String lock(String secret) {
        if (secret.isEmpty()) return "";
        try {
            Cipher cipher = Cipher.getInstance(HOW);
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] nonce = cipher.getIV(), data = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[nonce.length + data.length];
            System.arraycopy(nonce, 0, all, 0, nonce.length);
            System.arraycopy(data, 0, all, nonce.length, data.length);
            return Base64.encodeToString(all, Base64.NO_WRAP);
        } catch (GeneralSecurityException | IOException e) {
            // Better asked for again than lying around in the open
            android.util.Log.w("SwarmUI", "The key store doesn't work", e);
            return "";
        }
    }

    synchronized String unlock(String locked) {
        if (locked.isEmpty()) return "";
        try {
            byte[] all = Base64.decode(locked, Base64.DEFAULT);
            Cipher cipher = Cipher.getInstance(HOW);
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, NONCE));
            return new String(cipher.doFinal(all, NONCE, all.length - NONCE), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IOException | IllegalArgumentException e) {
            return "";
        }
    }
}
