package org.example.fluqa.util;

import java.util.Arrays;
import java.util.List;

/**
 * 行级清洗：去掉来源/版权/日期/摄影署名/图片说明等噪声。
 */
public class ContentCleaner {

    private static final List<String> LINE_PREFIXES_TO_DROP = Arrays.asList(
            "©", "来源", "來源", "发布", "发布日期", "发布时间", "更新", "更新时间",
            "新闻稿", "媒体通报", "图片来源", "图片版权", "摄影", "图片说明",
            "Photo", "Image credit", "Credit:", "Source:",
            "世卫组织/", "世界卫生组织/", "WHO/", "联合国/",
            "作者", "记者", "通讯员", "责编", "供稿", "供图"
    );

    public static String clean(String text) {
        if (text == null) return null;
        StringBuilder sb = new StringBuilder();
        for (String rawLine : text.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            if (shouldDrop(line)) continue;
            sb.append(line).append('\n');
        }
        String cleaned = sb.toString()
                .replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                .replaceAll("\\n{2,}", "\n")
                .replaceAll(" (?=[，。；！？、])", "")
                .trim();
        return cleaned;
    }

    private static boolean shouldDrop(String line) {
        // 短非句子多为标签/署名
        if (line.length() <= 3 && !line.matches(".*[。！？]$")) return true;

        String head = line.length() > 80 ? line.substring(0, 80) : line;
        for (String p : LINE_PREFIXES_TO_DROP) {
            if (head.startsWith(p)) return true;
        }
        // 行内包含“© 来源”等
        if (line.contains("© 来源") || line.contains("©來源")) return true;
        // 日期/时间
        if (line.matches("^\\d{4}年\\d{1,2}月\\d{1,2}日.*$")) return true;
        if (line.matches("^(20\\d{2}-\\d{2}-\\d{2}).*$")) return true;
        if (line.matches("^\\(?\\d{1,2}:\\d{2}(:\\d{2})?\\)?$")) return true;
        return false;
    }
}
