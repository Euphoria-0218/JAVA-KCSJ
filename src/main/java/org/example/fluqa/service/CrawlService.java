package org.example.fluqa.service;

import org.example.fluqa.model.Doc;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class CrawlService {

    private final IndexService indexService;

    public CrawlService(IndexService indexService) {
        this.indexService = indexService;
    }

    @Value("${fluqa.crawler.userAgent:FluQA-Bot/1.0}")
    private String userAgent;

    @Value("${fluqa.crawler.timeoutMs:10000}")
    private int timeoutMs;

    @Value("${fluqa.crawler.maxContentLength:200000}")
    private int maxContentLength;

    // 示例来源（可扩展/替换：使用权与 robots 规则由运行者自行负责）
    private static final List<String> DEFAULT_URLS = List.of(
            "https://www.who.int/zh/news-room/fact-sheets/detail/influenza-(seasonal)",
            "https://www.cdc.gov/flu/index.htm",
            "https://en.wikipedia.org/wiki/Influenza",
            "https://www.who.int/zh/activities/preparing-for-pandemic-influenza",
            "https://www.cdc.gov/flu/prevent/index.html"
    );

    public List<Doc> crawlDefault() {
        List<Doc> docs = new ArrayList<>();
        for (String url : DEFAULT_URLS) {
            fetchAndIndex(url).ifPresent(docs::add);
        }
        return docs;
    }

    public List<Doc> crawlUrls(List<String> urls) {
        List<Doc> docs = new ArrayList<>();
        for (String url : urls) {
            fetchAndIndex(url).ifPresent(docs::add);
        }
        return docs;
    }

    private Optional<Doc> fetchAndIndex(String url) {
        try {
            Document doc = Jsoup.connect(url)
                    .userAgent(userAgent)
                    .timeout(timeoutMs)
                    .ignoreHttpErrors(true)
                    .get();

            String title = Optional.ofNullable(doc.title()).orElse(url);
            String text = extractMainText(doc);

            if (text == null || text.isBlank()) return Optional.empty();

            if (text.length() > maxContentLength) {
                text = text.substring(0, maxContentLength);
            }

            Doc d = new Doc(title, url, text.trim());
            indexService.indexDoc(d);
            return Optional.of(d);
        } catch (Exception e) {
            System.err.println("Crawl error: " + url + " -> " + e.getMessage());
            return Optional.empty();
        }
    }

    private String extractMainText(Document doc) {
        // 清理导航/脚注
        doc.select("script, style, nav, header, footer, noscript, svg").remove();

        Elements candidates = new Elements();
        candidates.addAll(doc.select("article"));
        candidates.addAll(doc.select("main"));
        candidates.addAll(doc.select("div#content, div.content, div.article, section"));

        // 选择文本最多的容器作为主区域
        Element best = candidates.stream()
                .max(Comparator.comparingInt(e -> e.text().length()))
                .orElse(doc.body());

        // 去掉重复换行，规范化空白
        String text = best.text().replaceAll("\\s+", " ").trim();
        return text;
    }
}