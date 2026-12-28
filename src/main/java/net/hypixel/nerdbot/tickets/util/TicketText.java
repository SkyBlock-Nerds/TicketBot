package net.hypixel.nerdbot.tickets.util;

import lombok.experimental.UtilityClass;

import java.util.ArrayList;
import java.util.List;

/** Small text rules shared by ticket messages, forms, and transcripts. */
@UtilityClass
public class TicketText {

    /** The label as a heading: "Reason" becomes "Reason:", while "What happened?" stays as it is. */
    public static String labelHeading(String label) {
        return label.endsWith("?") || label.endsWith(":") ? label : label + ":";
    }

    public static List<String> splitLosslessly(String text, int maxLength) {
        List<String> chunks = new ArrayList<>();
        for (int start = 0; start < text.length();) {
            int end = Math.min(start + maxLength, text.length());
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))
                && Character.isLowSurrogate(text.charAt(end))) {
                end--;
            }
            if (end == start) {
                end = Math.min(start + 2, text.length());
            }
            chunks.add(text.substring(start, end));
            start = end;
        }
        return chunks;
    }

    public static String truncate(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength - 1) + "…";
    }
}
