package rw.misic.parkingmanager.utilities;

import org.apache.commons.lang3.RandomStringUtils;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

public final class UtilIdGenerator {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyMMdd");

    private UtilIdGenerator() {
    }

    public static String generateUUID() {
        return UUID.randomUUID().toString();
    }

    public static long generateNumeric(int length) {
        int adjustedLength = Math.max(length, 15);
        long min = (long) Math.pow(10, adjustedLength - 1);
        long max = min * 9;
        return min + (long) (SECURE_RANDOM.nextDouble() * max);
    }

    public static String generateFormatted() {
        String formattedTime = LocalDateTime.now().format(DATE_FORMATTER);
        String randomString = RandomStringUtils.random(10, 0, 0, true, true, null, SECURE_RANDOM).toUpperCase();
        return formattedTime + randomString;
    }

    public static String generateFormatted(String prefix, String postfix) {
        StringBuilder sb = new StringBuilder();
        if (prefix != null && !prefix.isEmpty()) sb.append(prefix);
        sb.append(generateFormatted());
        if (postfix != null && !postfix.isEmpty()) sb.append(postfix);
        return sb.toString();
    }
}
