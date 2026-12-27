package com.rutvik.payment.local.webhook;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class WebhookSecurityTest {
    @Test void explicitAddressesOnlyWithoutResolution() {
        // Pure policy checks. No connections or DNS requests.
        for (String host : List.of("localhost","[::1]","[::ffff:127.0.0.1]","10.1.1.1","127.0.0.1",
                "100.64.0.1","192.168.1.1","172.31.0.1","169.254.169.254","0.0.0.0","239.0.0.1",
                "192.0.2.1","198.18.0.1","203.0.113.1","168.63.129.16","8.8.8.8:8080",
                "user@8.8.8.8","127.1","2130706433","010.0.0.1","receiver.example")) {
            assertThat(WebhookSecurity.safe("https://"+host+"/events",false)).as(host).isFalse();
        }
        assertThat(WebhookSecurity.safe("https://8.8.8.8/events",false)).isTrue();
        assertThat(WebhookSecurity.safe("http://8.8.8.8/events",false)).isFalse();
        assertThat(WebhookSecurity.safe("https://8.8.8.8/events?token=x",false)).isFalse();
        assertThat(WebhookSecurity.safe("https://8.8.8.8/events#fragment",false)).isFalse();
        assertThat(WebhookSecurity.safe("https://8.8.8.8/../private",false)).isFalse();
        assertThat(WebhookSecurity.safe("bad uri",false)).isFalse();
        assertThat(WebhookSecurity.safe("http://127.0.0.1:9000/events",false)).isFalse();
        assertThat(WebhookSecurity.safe("http://127.0.0.1:9000/events",true)).isTrue();
    }

    @Test void requiresBothConfigurationAndTestProfile() {
        String url="http://127.0.0.1:9000/events";
        var env=new MockEnvironment();
        var off=new WebhookSecurity("",url,true,env);
        assertThatThrownBy(() -> off.destination(url)).isInstanceOf(IllegalStateException.class);
        var locked=new WebhookSecurity(UUID.randomUUID().toString(),url,true,env);
        assertThatThrownBy(() -> locked.destination(url)).isInstanceOf(IllegalArgumentException.class);
        env.setActiveProfiles("test");
        var fixture=new WebhookSecurity(UUID.randomUUID().toString(),url,true,env);
        assertThat(fixture.destination(url).getPort()).isEqualTo(9000);
        assertThatThrownBy(() -> fixture.destination(url+"2")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void backoffHasJitterAndBoundsRetryAfter() {
        assertThat(WebhookRetryPolicy.backoff(1,null)).isBetween(1000L,1500L);
        assertThat(WebhookRetryPolicy.backoff(3,"bad")).isBetween(4000L,6000L);
        assertThat(WebhookRetryPolicy.backoff(2,"999999")).isEqualTo(86400000L);
        String date=ZonedDateTime.now(ZoneOffset.UTC).plusMinutes(1).format(DateTimeFormatter.RFC_1123_DATE_TIME);
        assertThat(WebhookRetryPolicy.backoff(1,date)).isBetween(55000L,61000L);
    }

    @Test void reservedNetworkEdgesAndLoopbackPortLimits() {
        for (String host : List.of("100.127.255.255", "172.16.0.0", "192.88.99.1",
                "198.19.255.255", "198.51.100.1", "224.0.0.0")) {
            assertThat(WebhookSecurity.safe("https://"+host+"/events", false)).as(host).isFalse();
        }
        for (String host : List.of("100.63.255.255", "100.128.0.0", "172.15.255.255", "172.32.0.0",
                "169.253.1.1", "192.88.98.1", "198.51.99.1", "203.0.112.1", "203.1.113.1")) {
            assertThat(WebhookSecurity.safe("https://"+host+":443/events", false)).as(host).isTrue();
        }
        assertThat(WebhookSecurity.safe(null, false)).isFalse();
        assertThat(WebhookSecurity.safe("https://8.8.8.8/"+"x".repeat(1024), false)).isFalse();
        for (int port : List.of(1023, 1024, 65535, 65536)) {
            assertThat(WebhookSecurity.safe("http://127.0.0.1:"+port+"/events", true))
                    .isEqualTo(port >= 1024 && port <= 65535);
        }
    }
}
