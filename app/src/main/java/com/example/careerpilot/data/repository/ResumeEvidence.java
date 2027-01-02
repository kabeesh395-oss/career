package com.example.careerpilot.data.repository;

import java.util.regex.Pattern;

/** Text cues for practice feedback only. A match does not verify a candidate's claim. */
public final class ResumeEvidence {
    private ResumeEvidence() {}

    private static final String NUMBER = "\\d++(?:,\\d{3})*+(?:\\.\\d++)?";
    private static final String UNITS =
            "percent|ms|milliseconds?|s|sec(?:onds?)?|mins?|minutes?|hrs?|hours?|days?|weeks?|"
            + "qps|rps|[kmgt]b|x|times|users?|customers?|clients?|requests?|transactions?|"
            + "downloads?|installs?|records?|orders?|tickets?|tests?|devices?|servers?|"
            + "projects?|teams?|people|students?|usd|inr|rupees?|dollars?";
    private static final Pattern MEASUREMENT = Pattern.compile(
            "(?<![\\p{L}\\p{N}_.])(?:"
            + "[$€£₹][ \\t]*" + NUMBER + "(?:[kmb])?\\b|"
            + NUMBER + "[ \\t]*(?:%|×|(?:(?:[kmb]|million|billion|thousand)[ \\t]*)?(?:"
            + UNITS + ")\\b))", Pattern.CASE_INSENSITIVE);
    private static final Pattern ACTION = Pattern.compile(
            "^[ \\t]*(?:[•▪‣*–—-][ \\t]*|\\d+[.)][ \\t]+)?"
            + "(?:architected|developed|implemented|led|orchestrated|engineered|built|"
            + "reduced|increased|scaled|optimized|improved|served|delivered|automated)\\b",
            Pattern.MULTILINE | Pattern.CASE_INSENSITIVE);

    public static boolean hasMeasurement(String text) {
        return MEASUREMENT.matcher(text).find();
    }

    public static boolean startsWithAction(String text) {
        return ACTION.matcher(text).find();
    }
}
