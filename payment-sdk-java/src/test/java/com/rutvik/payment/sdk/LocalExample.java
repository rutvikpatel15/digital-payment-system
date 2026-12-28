package com.rutvik.payment.sdk;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.UUID;

/** Explicit, single-operation CLI for disposable local accounts with simulated funds. */
public final class LocalExample {
    private static String env(String name) {
        var value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Set " + name);
        return value;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Supply one operation");
        String origin = System.getenv().getOrDefault("DEMO_ORIGIN", "http://127.0.0.1:8181");
        if (!origin.matches("http://(127[.]0[.]0[.]1|localhost):[0-9]{1,5}"))
            throw new IllegalArgumentException("Use a loopback origin");
        String token = System.getenv("DEMO_ACCESS_TOKEN");
        if (token == null || token.isBlank()) {
            try (var auth = PaymentClient.builder().baseUrl(origin).build()) {
                token = auth.login(new PaymentClient.Credentials(env("DEMO_EMAIL"), env("DEMO_PASSWORD")))
                        .accessToken();
            }
        }
        try (var client = PaymentClient.builder().baseUrl(origin).accessToken(token).build()) {
            switch (args[0]) {
                case "balance" -> System.out.println(client.wallet(wallet()).balance());
                case "history" -> {
                    var today = LocalDate.now();
                    client.transactions(wallet(), "", today.minusDays(30), today, 0)
                            .forEach(System.out::println);
                }
                case "create", "transfer" -> {
                    var movement = new PaymentClient.Movement(wallet(), UUID.fromString(env("DEMO_DESTINATION")),
                            new BigDecimal(env("DEMO_AMOUNT")));
                    String key = env("DEMO_KEY");
                    if ("create".equals(args[0])) System.out.println(client.createPayment(movement, key));
                    else System.out.println(client.transfer(movement, key));
                }
                case "status" -> System.out.println(client.payment(payment()));
                case "cancel" -> System.out.println(client.cancel(payment()));
                case "partial" -> System.out.println(client.refund(payment(),
                        new BigDecimal(env("DEMO_AMOUNT")), env("DEMO_KEY")));
                case "refund" -> System.out.println(client.refund(payment()));
                case "receipt" -> Files.write(Path.of(payment() + ".pdf"), client.receipt(payment()),
                        StandardOpenOption.CREATE_NEW);
                default -> throw new IllegalArgumentException("Unknown operation");
            }
        }
    }

    private static UUID wallet() { return UUID.fromString(env("DEMO_WALLET")); }
    private static UUID payment() { return UUID.fromString(env("DEMO_PAYMENT")); }
}
