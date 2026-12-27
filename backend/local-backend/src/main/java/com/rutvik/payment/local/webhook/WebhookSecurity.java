package com.rutvik.payment.local.webhook;

import java.net.URI;
import java.security.GeneralSecurityException;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import static java.nio.charset.StandardCharsets.UTF_8;

@Component
final class WebhookSecurity {
    private final byte[] master;
    private final List<String> allowed;
    private final boolean fixture;

    WebhookSecurity(@Value("${WEBHOOK_MASTER_KEY:}") String key,
                    @Value("${WEBHOOK_DESTINATIONS:}") String endpoints,
                    @Value("${WEBHOOK_TEST_LOOPBACK:false}") boolean loopback,
                    Environment environment) {
        master = key.getBytes(UTF_8);
        allowed = Arrays.stream(endpoints.split(",")).map(String::strip).toList();
        fixture = loopback && environment.acceptsProfiles(Profiles.of("test & !prod & !local"));
    }

    boolean configured() { return master.length >= 32; }

    URI destination(String value) {
        if (!configured()) throw new IllegalStateException("Webhook signing is not configured");
        if (!allowed.contains(value) || !safe(value, fixture)) {
            throw new IllegalArgumentException("Webhook destination is not permitted");
        }
        return URI.create(value);
    }

    // Only canonical numeric hosts. No DNS resolution between validation and connection.
    static boolean safe(String raw, boolean fixture) {
        if (raw == null || raw.length() > 1024) return false;
        URI uri;
        try { uri = URI.create(raw); }
        catch (IllegalArgumentException invalid) { return false; }
        String host = uri.getHost();
        if (host == null || uri.getUserInfo()!=null || uri.getRawQuery()!=null || uri.getFragment()!=null
                || !uri.getRawPath().matches("/[A-Za-z0-9/_-]*")) return false;
        if (fixture) return raw.startsWith("http://127.0.0.1:") && host.equals("127.0.0.1")
                && uri.getPort()>=1024 && uri.getPort()<=65535;
        if (!"https".equals(uri.getScheme()) || (uri.getPort()!=-1 && uri.getPort()!=443)
                || !host.matches("(0|[1-9][0-9]{0,2})([.](0|[1-9][0-9]{0,2})){3}")) return false;
        int[] ip = Arrays.stream(host.split("[.]")).mapToInt(Integer::parseInt).toArray();
        int a=ip[0], b=ip[1], c=ip[2];
        return Arrays.stream(ip).allMatch(i -> i<=255) && a>0 && a<224 && a!=10 && a!=127
                && !(a==100 && b>=64 && b<=127) && !(a==169 && b==254)
                && !(a==172 && b>=16 && b<=31) && !(a==192 && (b==0 || b==168 || b==88 && c==99))
                && !(a==198 && (b==18 || b==19 || b==51 && c==100))
                && !(a==203 && b==0 && c==113) && !host.equals("168.63.129.16");
    }

    // A fresh random version changes the per-subscription signing key without persisting it.
    String secret(UUID subscription, UUID version) {
        if (!configured()) throw new IllegalStateException("Webhook signing is not configured");
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                mac(master, "webhook-v1:" + subscription + ":" + version));
    }

    String sign(UUID subscription, UUID version, long time, String body) {
        return "v1=" + HexFormat.of().formatHex(mac(secret(subscription, version).getBytes(UTF_8), time+"."+body));
    }

    private static byte[] mac(byte[] key, String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(input.getBytes(UTF_8));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Webhook signing unavailable");
        }
    }
}
