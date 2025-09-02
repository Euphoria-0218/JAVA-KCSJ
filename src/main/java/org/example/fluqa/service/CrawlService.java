package org.example.fluqa.service;

import org.example.fluqa.model.Doc;
import org.example.fluqa.util.ContentCleaner;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
public class CrawlService {

    private final IndexService indexService;

    public CrawlService(IndexService indexService) {
        this.indexService = indexService;
    }

    // 基本抓取参数
    @Value("${fluqa.crawler.userAgent:FluQA-Bot/1.0}")
    private String userAgent;

    @Value("${fluqa.crawler.timeoutMs:10000}")
    private int timeoutMs;

    @Value("${fluqa.crawler.maxContentLength:200000}")
    private int maxContentLength;

    // 扩展抓取参数
    @Value("${fluqa.crawler.maxPages:500}")
    private int maxPages;

    @Value("${fluqa.crawler.maxDepth:2}")
    private int maxDepth;

    @Value("${fluqa.crawler.maxPerDomain:200}")
    private int maxPerDomain;

    @Value("${fluqa.crawler.politenessDelayMs:800}")
    private long politenessDelayMs;

    @Value("${fluqa.crawler.respectRobots:false}")
    private boolean respectRobots;

    // 域名白名单
    @Value("${fluqa.crawler.allowedDomains:who.int,cdc.gov,wikipedia.org}")
    private String allowedDomainsCsv;

    // include / exclude 正则（爬虫阶段）
    @Value("${fluqa.crawler.includePatterns:}")
    private String includePatternsCsv;

    // 默认新增排除 news/press/covid 等路径，避免把新闻稿/长新冠混入
    @Value("${fluqa.crawler.excludePatterns:(?i)(/news/|/press|/media|/events|/stories|/campaigns|covid|coronavirus)|.*\\.(png|jpg|jpeg|gif|svg|webp|css|js|mp4|mp3|zip|gz|pdf)(\\?.*)?$}")
    private String excludePatternsCsv;

    @Value("${fluqa.crawler.useSitemap:true}")
    private boolean useSitemap;

    @Value("${fluqa.crawler.maxSitemapUrls:1000}")
    private int maxSitemapUrls;

    // 默认种子（可从配置覆盖）
    @Value("#{'${fluqa.crawler.seeds:https://www.who.int/zh/news-room/fact-sheets/detail/influenza-(seasonal),https://www.cdc.gov/flu/index.htm,https://en.wikipedia.org/wiki/Influenza,https://www.who.int/zh/activities/preparing-for-pandemic-influenza,https://www.cdc.gov/flu/prevent/index.html}'.split(',')}")
    private List<String> seedUrls;

    // 运行时状态
    private final Set<String> visited = ConcurrentHashMap.newKeySet();
    private final Set<String> contentHashes = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> domainCount = new HashMap<>();
    private final Map<String, Long> lastFetchTime = new HashMap<>();
    private Set<String> allowedDomains;
    private List<Pattern> includePatterns;
    private List<Pattern> excludePatterns;

    // 简化 robots
    private final Map<String, RobotsRules> robotsCache = new HashMap<>();

    public List<Doc> crawlDefault() {
        return crawlBreadthFirst(seedUrls);
    }

    public List<Doc> crawlUrls(List<String> urls) {
        return crawlBreadthFirst(urls);
    }

    public synchronized List<Doc> crawlBreadthFirst(List<String> seeds) {
        initConfig();

        Queue<UrlNode> queue = new ArrayDeque<>();
        Set<String> enqueued = new HashSet<>();

        // seeds + sitemap
        List<String> expandedSeeds = new ArrayList<>(normalizeAll(seeds));
        if (useSitemap) {
            expandedSeeds.addAll(discoverFromSitemaps(seeds));
        }
        for (String s : expandedSeeds) {
            if (shouldEnqueue(s, 0) && enqueued.add(s)) {
                queue.add(new UrlNode(s, 0));
            }
        }

        List<Doc> docs = new ArrayList<>();
        int indexed = 0;

        while (!queue.isEmpty() && indexed < maxPages) {
            UrlNode node = queue.poll();
            String url = node.url();
            int depth = node.depth();

            if (visited.contains(url)) continue;
            String domain = domainOf(url);
            if (!incrementDomainCount(domain)) continue;

            applyPoliteness(domain);

            try {
                Document doc = Jsoup.connect(url)
                        .userAgent(userAgent)
                        .timeout(timeoutMs)
                        .ignoreHttpErrors(true)
                        .get();

                String ct = doc.connection().response().contentType();
                if (ct != null && !ct.toLowerCase(Locale.ROOT).contains("text/html")) {
                    continue;
                }

                String title = Optional.ofNullable(doc.title()).filter(t -> !t.isBlank()).orElse(url);
                String text = extractMainText(doc);
                if (text == null || text.isBlank()) continue;

                if (text.length() > maxContentLength) {
                    text = text.substring(0, maxContentLength);
                }

                String hash = sha256(text);
                if (!contentHashes.add(hash)) {
                    continue;
                }

                Doc d = new Doc(title, url, text.trim());
                indexService.indexDoc(d);
                docs.add(d);
                indexed++;

                if (depth < maxDepth) {
                    for (String link : extractLinks(doc, url)) {
                        if (shouldEnqueue(link, depth + 1) && enqueued.add(link)) {
                            queue.add(new UrlNode(link, depth + 1));
                        }
                    }
                }
            } catch (Exception e) {
                System.err.println("Crawl error: " + url + " -> " + e.getMessage());
            } finally {
                visited.add(url);
                lastFetchTime.put(domain, System.currentTimeMillis());
            }
        }
        return docs;
    }

    private void initConfig() {
        visited.clear();
        contentHashes.clear();
        domainCount.clear();
        lastFetchTime.clear();

        allowedDomains = new HashSet<>();
        if (allowedDomainsCsv != null && !allowedDomainsCsv.isBlank()) {
            for (String d : allowedDomainsCsv.split(",")) {
                String t = d.trim().toLowerCase(Locale.ROOT);
                if (!t.isEmpty()) allowedDomains.add(stripWww(t));
            }
        }

        includePatterns = compilePatterns(includePatternsCsv);
        excludePatterns = compilePatterns(excludePatternsCsv);
    }

    private List<Pattern> compilePatterns(String csv) {
        List<Pattern> list = new ArrayList<>();
        if (csv == null || csv.isBlank()) return list;
        for (String p : csv.split(",")) {
            String t = p.trim();
            if (!t.isEmpty()) {
                try { list.add(Pattern.compile(t)); } catch (Exception ignored) {}
            }
        }
        return list;
    }

    private List<String> discoverFromSitemaps(List<String> seeds) {
        Set<String> urls = new LinkedHashSet<>();
        for (String s : normalizeAll(seeds)) {
            String domain = domainOf(s);
            if (domain == null) continue;

            List<String> sitemapCandidates = List.of(
                    "https://" + domain + "/sitemap.xml",
                    "https://" + domain + "/sitemap_index.xml",
                    "http://" + domain + "/sitemap.xml",
                    "http://" + domain + "/sitemap_index.xml"
            );

            for (String sm : sitemapCandidates) {
                try {
                    Document xml = Jsoup.connect(sm)
                            .userAgent(userAgent)
                            .timeout(timeoutMs)
                            .ignoreHttpErrors(true)
                            .ignoreContentType(true)
                            .parser(Parser.xmlParser())
                            .get();

                    for (Element loc : xml.select("url > loc, sitemap > loc")) {
                        String u = normalizeUrl(loc.text(), null);
                        if (u == null) continue;
                        if (!isHtmlLike(u)) continue;
                        if (!isAllowedDomain(u)) continue;
                        if (!passesPatternFilters(u)) continue;
                        urls.add(u);
                        if (urls.size() >= maxSitemapUrls) break;
                    }
                } catch (Exception ignored) {}
                if (urls.size() >= maxSitemapUrls) break;
            }
        }
        return new ArrayList<>(urls);
    }

    private boolean incrementDomainCount(String domain) {
        if (domain == null) return false;
        int c = domainCount.getOrDefault(domain, 0);
        if (c >= maxPerDomain) return false;
        domainCount.put(domain, c + 1);
        return true;
    }

    private void applyPoliteness(String domain) {
        if (domain == null || politenessDelayMs <= 0) return;
        long now = System.currentTimeMillis();
        long last = lastFetchTime.getOrDefault(domain, 0L);
        long wait = politenessDelayMs - (now - last);
        if (wait > 0) {
            try { Thread.sleep(wait); } catch (InterruptedException ignored) {}
        }
    }

    private boolean shouldEnqueue(String url, int depth) {
        if (url == null) return false;
        if (depth > maxDepth) return false;
        if (visited.contains(url)) return false;
        if (!isHtmlLike(url)) return false;
        if (!isAllowedDomain(url)) return false;
        if (!passesPatternFilters(url)) return false;
        if (respectRobots && !isAllowedByRobots(url)) return false;
        return true;
    }

    private boolean passesPatternFilters(String url) {
        if (!includePatterns.isEmpty()) {
            boolean any = includePatterns.stream().anyMatch(p -> p.matcher(url).find());
            if (!any) return false;
        }
        if (!excludePatterns.isEmpty()) {
            boolean ex = excludePatterns.stream().anyMatch(p -> p.matcher(url).find());
            if (ex) return false;
        }
        return true;
    }

    private boolean isAllowedDomain(String url) {
        if (allowedDomains == null || allowedDomains.isEmpty()) return true;
        String host = domainOf(url);
        if (host == null) return false;
        host = stripWww(host);
        for (String allowed : allowedDomains) {
            if (host.equals(allowed) || host.endsWith("." + allowed)) {
                return true;
            }
        }
        return false;
    }

    private String stripWww(String host) {
        if (host == null) return null;
        if (host.toLowerCase(Locale.ROOT).startsWith("www.")) return host.substring(4);
        return host;
    }

    private String domainOf(String url) {
        try { return new URI(url).getHost(); } catch (Exception e) { return null; }
    }

    private List<String> extractLinks(Document doc, String baseUrl) {
        Set<String> out = new LinkedHashSet<>();
        for (Element a : doc.select("a[href]")) {
            String href = a.attr("href");
            String u = normalizeUrl(baseUrl, href);
            if (u != null) out.add(u);
        }
        return new ArrayList<>(out);
    }

    private String normalizeUrl(String baseUrl, String href) {
        try {
            URL abs = (href == null || href.isBlank())
                    ? new URL(baseUrl)
                    : new URL(new URL(baseUrl), href);

            String protocol = abs.getProtocol().toLowerCase(Locale.ROOT);
            if (!protocol.equals("http") && !protocol.equals("https")) return null;

            URI uri = new URI(
                    abs.getProtocol(),
                    abs.getUserInfo(),
                    abs.getHost(),
                    abs.getPort(),
                    abs.getPath(),
                    normalizeQuery(abs.getQuery()),
                    null
            );
            String s = uri.toString();
            if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> normalizeAll(List<String> urls) {
        List<String> out = new ArrayList<>();
        for (String u : urls) {
            String n = normalizeUrl(u, null);
            if (n != null) out.add(n);
        }
        return out;
    }

    private String normalizeQuery(String q) {
        if (q == null || q.isBlank()) return null;
        String[] drop = {"utm_source","utm_medium","utm_campaign","utm_term","utm_content","gclid","fbclid"};
        Set<String> dropSet = new HashSet<>(Arrays.asList(drop));
        Map<String, List<String>> kv = new LinkedHashMap<>();
        for (String p : q.split("&")) {
            int i = p.indexOf('=');
            String k = i >= 0 ? p.substring(0, i) : p;
            String v = i >= 0 ? p.substring(i + 1) : "";
            if (!dropSet.contains(k.toLowerCase(Locale.ROOT))) {
                kv.computeIfAbsent(k, x -> new ArrayList<>()).add(v);
            }
        }
        if (kv.isEmpty()) return null;
        List<String> parts = new ArrayList<>();
        kv.keySet().stream().sorted().forEach(k -> kv.get(k).forEach(v -> parts.add(k + "=" + v)));
        return String.join("&", parts);
    }

    private boolean isHtmlLike(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.matches(".*\\.(png|jpg|jpeg|gif|svg|webp|ico|css|js|mp4|mp3|wav|avi|mov|zip|gz|rar|7z|pdf)(\\?.*)?$")) {
            return false;
        }
        return true;
    }

    private String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private String extractMainText(Document doc) {
        // 1) 移除明显的非正文区域
        doc.select("script, style, nav, header, footer, noscript, svg, iframe, form").remove();
        doc.select("figure, figcaption, aside, .breadcrumb, .breadcrumbs, [aria-label=breadcrumb]").remove();
        doc.select(".byline, .author, .meta, time, .date, .dateline, .share, .social, .tags, .copyright").remove();

        // 2) 候选容器
        Elements candidates = new Elements();
        candidates.addAll(doc.select("article"));
        candidates.addAll(doc.select("main"));
        candidates.addAll(doc.select("div#content, div.content, div.article, section"));

        Element best = candidates.stream()
                .max(Comparator.comparingInt(e -> e.text().length()))
                .orElse(doc.body());

        // 3) 用块级元素收集段落，保留换行，便于行级清洗
        List<String> blocks = new ArrayList<>();
        for (Element el : best.select("h1, h2, h3, p, li")) {
            String t = el.text().replaceAll("\\s+", " ").trim();
            if (!t.isEmpty()) blocks.add(t);
        }
        if (blocks.isEmpty()) {
            String fallback = best.text().replaceAll("\\s+", " ").trim();
            blocks.add(fallback);
        }
        String rough = String.join("\n", blocks);

        // 4) 行级清洗
        String cleaned = ContentCleaner.clean(rough);

        // 5) 过短则当作失败
        if (cleaned == null || cleaned.length() < 150) return null;

        return cleaned;
    }

    private boolean isAllowedByRobots(String url) {
        try {
            URI uri = new URI(url);
            String base = uri.getScheme() + "://" + uri.getHost() + (uri.getPort() > 0 ? (":" + uri.getPort()) : "");
            RobotsRules rules = robotsCache.computeIfAbsent(base, b -> fetchRobots(b + "/robots.txt"));
            return rules.isAllowed(uri.getPath());
        } catch (Exception e) {
            return true;
        }
    }

    private RobotsRules fetchRobots(String robotsUrl) {
        try {
            String body = Jsoup.connect(robotsUrl)
                    .userAgent(userAgent)
                    .timeout((int) Duration.ofSeconds(5).toMillis())
                    .ignoreHttpErrors(true)
                    .ignoreContentType(true)
                    .execute()
                    .body();

            List<String> disallow = new ArrayList<>();
            String ua = null;
            for (String line : body.split("\\r?\\n")) {
                String l = line.trim();
                if (l.isEmpty() || l.startsWith("#")) continue;
                String[] kv = l.split(":", 2);
                if (kv.length < 2) continue;
                String k = kv[0].trim().toLowerCase(Locale.ROOT);
                String v = kv[1].trim();

                if (k.equals("user-agent")) {
                    ua = v.toLowerCase(Locale.ROOT);
                } else if (k.equals("disallow")) {
                    if (ua == null || ua.equals("*") || userAgent.toLowerCase(Locale.ROOT).contains(ua)) {
                        disallow.add(v);
                    }
                }
            }
            return new RobotsRules(disallow);
        } catch (Exception e) {
            return new RobotsRules(Collections.emptyList());
        }
    }

    private record UrlNode(String url, int depth) {}

    private static class RobotsRules {
        final List<String> disallow;
        RobotsRules(List<String> disallow) { this.disallow = disallow; }
        boolean isAllowed(String path) {
            if (disallow == null || disallow.isEmpty()) return true;
            if (path == null || path.isEmpty()) path = "/";
            for (String d : disallow) {
                if (d == null || d.isEmpty()) continue;
                if (d.equals("/")) return false;
                if (path.startsWith(d)) return false;
            }
            return true;
        }
    }
}