package io.github.eugeniusz_gienek.swarmui.net;

import java.io.ByteArrayInputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Whom to believe over https. That's everybody the phone believes anyway, root CAs that the user has installed in Android
 * included, plus what was added for this one server: a root CA from a file, or exactly this certificate.
 *
 * <p>There's no "believe everybody" here, on purpose.
 */
public final class Trust implements HostnameVerifier {
    /** Nobody vouches for these. */
    static final class Refused extends CertificateException {
        final transient List<X509Certificate> chain;
        final boolean expired;

        Refused(X509Certificate[] chain, boolean expired, Throwable cause) {
            super(cause.getMessage(), cause);
            this.chain = Arrays.asList(chain);
            this.expired = expired;
        }
    }

    private final List<X509Certificate> exact;
    private final List<X509TrustManager> managers = new ArrayList<>();
    private final SSLSocketFactory factory;
    private volatile List<X509Certificate> wrongName;

    /**
     * @param roots certificates that may sign others, or stand for themselves
     * @param exact only these very certificates, whatever name is in them
     */
    public Trust(Collection<X509Certificate> roots, Collection<X509Certificate> exact) {
        this.exact = new ArrayList<>(exact);
        try {
            managers.add(manager(null));
            if (!roots.isEmpty()) {
                KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
                try {
                    store.load(null, null);
                } catch (java.io.IOException e) {
                    throw new GeneralSecurityException(e);
                }
                int n = 0;
                for (X509Certificate root : roots) store.setCertificateEntry("root" + n++, root);
                managers.add(manager(store));
            }
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{new Everyone()}, null);
            factory = context.getSocketFactory();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static X509TrustManager manager(KeyStore store) throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(store);
        for (TrustManager manager : factory.getTrustManagers()) if (manager instanceof X509TrustManager) return (X509TrustManager) manager;
        throw new GeneralSecurityException("No X.509 trust manager");
    }

    public SSLSocketFactory factory() {
        return factory;
    }

    /** The certificates of the last server that was somebody else than expected, or null. */
    List<X509Certificate> wrongName() {
        return wrongName;
    }

    @Override
    public boolean verify(String host, SSLSession session) {
        try {
            Certificate[] shown = session.getPeerCertificates();
            X509Certificate own = (X509Certificate) shown[0];
            // The user has looked at exactly this one, so it doesn't matter what it calls itself
            if (exact.contains(own) || Names.fit(host, own)) {
                wrongName = null;
                return true;
            }
            List<X509Certificate> chain = new ArrayList<>();
            for (Certificate one : shown) chain.add((X509Certificate) one);
            wrongName = chain;
        } catch (SSLPeerUnverifiedException | ClassCastException ignored) {
            // Nobody there to verify
        }
        return false;
    }

    private void check(X509Certificate[] chain, String type) throws CertificateException {
        if (chain == null || chain.length == 0) throw new CertificateException("No certificate");
        if (exact.contains(chain[0])) return;
        CertificateException last = null;
        for (X509TrustManager manager : managers) {
            try {
                manager.checkServerTrusted(chain, type);
                return;
            } catch (CertificateException e) {
                // The last one is the user's own, and what it says is closer to the point
                last = e;
            }
        }
        boolean expired = false;
        for (X509Certificate one : chain) {
            try {
                one.checkValidity();
            } catch (CertificateException e) {
                expired = true;
            }
        }
        throw new Refused(chain, expired, last);
    }

    private final class Everyone extends X509ExtendedTrustManager {
        @Override
        public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
            check(chain, type);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String type, Socket socket) throws CertificateException {
            check(chain, type);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String type, SSLEngine engine) throws CertificateException {
            check(chain, type);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
            throw new CertificateException("Not a server");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String type, Socket socket) throws CertificateException {
            throw new CertificateException("Not a server");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String type, SSLEngine engine) throws CertificateException {
            throw new CertificateException("Not a server");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    /** All certificates in a file: PEM with any text around it, or DER, or a PKCS#7 bundle. Empty if there are none. */
    public static List<X509Certificate> read(byte[] file) {
        List<X509Certificate> found = new ArrayList<>();
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            String text = new String(file, StandardCharsets.ISO_8859_1);
            String begin = "-----BEGIN CERTIFICATE-----", end = "-----END CERTIFICATE-----";
            for (int at = text.indexOf(begin); at >= 0; at = text.indexOf(begin, at + 1)) {
                int stop = text.indexOf(end, at);
                if (stop < 0) break;
                byte[] one = text.substring(at, stop + end.length()).getBytes(StandardCharsets.ISO_8859_1);
                add(found, factory.generateCertificates(new ByteArrayInputStream(one)));
            }
            if (found.isEmpty()) add(found, factory.generateCertificates(new ByteArrayInputStream(file)));
        } catch (CertificateException ignored) {
            // Not a certificate then
        }
        return found;
    }

    private static void add(List<X509Certificate> to, Collection<? extends Certificate> from) {
        for (Certificate one : from) if (one instanceof X509Certificate && !to.contains(one)) to.add((X509Certificate) one);
    }

    /** Whether it may sign others. A server's own certificate mostly may not. */
    public static boolean authority(X509Certificate certificate) {
        return certificate.getBasicConstraints() >= 0 || (certificate.getVersion() < 3 && selfSigned(certificate));
    }

    public static boolean selfSigned(X509Certificate certificate) {
        return certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal());
    }

    /** AB:CD:..., the way openssl and browsers show it. */
    public static String fingerprint(X509Certificate certificate) {
        try {
            StringBuilder text = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded())) {
                if (text.length() > 0) text.append(':');
                text.append(String.format(Locale.ROOT, "%02X", b));
            }
            return text.toString();
        } catch (GeneralSecurityException e) {
            return "?";
        }
    }

    /** "CN" of a name if it has one, else whatever there is. */
    public static String shortName(javax.security.auth.x500.X500Principal name) {
        String all = name.getName();
        for (String key : new String[]{"CN=", "O=", "OU="}) {
            for (String part : all.split("(?<!\\\\),")) {
                if (part.trim().startsWith(key)) return part.trim().substring(key.length()).replace("\\", "");
            }
        }
        return all;
    }
}
