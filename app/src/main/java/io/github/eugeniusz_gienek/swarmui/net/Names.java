package io.github.eugeniusz_gienek.swarmui.net;

import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** Which names a certificate is for. */
public final class Names {
    private static final int DNS = 2, IP = 7;

    private Names() {
    }

    /** Names and addresses, as they are in the certificate. The old common name isn't one of them, it hasn't counted for years. */
    public static List<String> of(X509Certificate certificate) {
        List<String> names = new ArrayList<>();
        try {
            Collection<List<?>> all = certificate.getSubjectAlternativeNames();
            if (all == null) return names;
            for (List<?> one : all) {
                int type = (Integer) one.get(0);
                if ((type == DNS || type == IP) && one.get(1) instanceof String) names.add((String) one.get(1));
            }
        } catch (CertificateParsingException ignored) {
            // Then it's for nobody
        }
        return names;
    }

    public static boolean fit(String host, X509Certificate certificate) {
        String wanted = plain(host);
        for (String name : of(certificate)) if (fits(wanted, plain(name))) return true;
        return false;
    }

    private static boolean fits(String host, String name) {
        if (host.equals(name)) return true;
        // *.home.lan is for nas.home.lan, but neither for home.lan nor for a.nas.home.lan
        if (!name.startsWith("*.") || address(host)) return false;
        int dot = host.indexOf('.');
        return dot > 0 && host.substring(dot).equals(name.substring(1)) && name.indexOf('.', 2) > 0;
    }

    /** Whether it's a number, like 192.168.0.5 or fe80::1, and not a name. */
    public static boolean address(String host) {
        return host.indexOf(':') >= 0 || host.matches("\\d{1,3}(\\.\\d{1,3}){3}");
    }

    private static String plain(String host) {
        String name = host.toLowerCase(Locale.ROOT);
        if (name.startsWith("[") && name.endsWith("]")) name = name.substring(1, name.length() - 1);
        if (name.endsWith(".")) name = name.substring(0, name.length() - 1);
        if (name.indexOf(':') >= 0) {
            // The same IPv6 address can be written in many ways
            try {
                return java.net.InetAddress.getByName(name).getHostAddress();
            } catch (java.net.UnknownHostException ignored) {
                return name;
            }
        }
        return name;
    }
}
