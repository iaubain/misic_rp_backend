package rw.misic.parkingmanager.utilities;

import rw.misic.parkingmanager.utilities.datatype.Pair;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class UtilMsisdnSanitizer {

    private static final String COUNTRY_CODE = "250";
    private static final List<Pair<Pair<String, String>, Pattern>> patterns = new ArrayList<>();

    static {
        Map<String, String> env = System.getenv();
        String mtnPattern = env.getOrDefault("MTN_PATTERN", "^(?:78|078|25078|79|079|25079)");
        String airtelPattern = env.getOrDefault("AIRTEL_PATTERN", "^(?:72|072|25072|73|073|25073)");

        patterns.add(Pair.of(Pair.of("MTN", "0"), Pattern.compile(mtnPattern)));
        patterns.add(Pair.of(Pair.of("AIRTEL", "1"), Pattern.compile(airtelPattern)));
    }

    private UtilMsisdnSanitizer() {
    }

    public static String sanitizeMsisdn(String msisdn) {
        if (msisdn == null || msisdn.isBlank()) return null;
        msisdn = msisdn.replaceAll("\\D", "");
        if (msisdn.startsWith("0") && msisdn.length() > 1) {
            msisdn = COUNTRY_CODE + msisdn.substring(1);
        } else if (!msisdn.startsWith(COUNTRY_CODE) && msisdn.length() >= 9) {
            msisdn = COUNTRY_CODE + msisdn;
        }
        return msisdn.matches("^250\\d{9}$") ? msisdn : null;
    }

    public static String getMsisdnOperator(String operatorCode, String msisdn) {
        return patterns.stream()
                .filter(operator -> operator.getFirst().getSecond().equalsIgnoreCase(operatorCode))
                .filter(pattern -> pattern.getSecond().matcher(msisdn).find())
                .map(Pair::getFirst)
                .findFirst()
                .map(Pair::getFirst)
                .orElse(null);
    }

    public static Pair<String, String> getSanitizedMsisdnAndOperator(String operatorCode, String msisdn) {
        String sanitizedMsisdn = sanitizeMsisdn(msisdn);
        if (sanitizedMsisdn == null) {
            throw new IllegalArgumentException("Invalid msisdn: " + msisdn);
        }
        String operator = getMsisdnOperator(operatorCode, sanitizedMsisdn);
        if (operator == null) {
            throw new IllegalArgumentException("Invalid operator: " + msisdn);
        }
        return new Pair<>(sanitizedMsisdn, operator);
    }
}
