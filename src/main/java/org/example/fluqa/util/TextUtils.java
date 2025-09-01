package org.example.fluqa.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class TextUtils {
    private static final Pattern SENTENCE_SPLIT = Pattern.compile("[。！？!?\\n]+");

    // 简单的中文句子切分
    public static List<String> splitSentences(String text) {
        List<String> result = new ArrayList<>();
        if (text == null) return result;
        String[] parts = SENTENCE_SPLIT.split(text);
        for (String p : parts) {
            String s = p.trim();
            if (!s.isEmpty()) result.add(s);
        }
        return result;
    }

    // 简单裁剪长度
    public static String truncate(String s, int maxLen) {
        if (s == null) return null;
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "…";
    }

    // 关键词基于包含次数的粗糙打分
    public static int countMatches(String haystack, String needle) {
        if (haystack == null || needle == null || needle.isEmpty()) return 0;
        int count = 0, idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) >= 0) {
            count++; idx += needle.length();
        }
        return count;
    }
}
