package org.example.fluqa.controller;

import org.example.fluqa.model.Doc;
import org.example.fluqa.service.CrawlService;
import org.example.fluqa.service.IndexService;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final CrawlService crawlService;
    private final IndexService indexService;

    public AdminController(CrawlService crawlService, IndexService indexService) {
        this.crawlService = crawlService;
        this.indexService = indexService;
    }

    public static class UrlList {
        public List<String> urls;
        public List<String> getUrls() { return urls; }
        public void setUrls(List<String> urls) { this.urls = urls; }
    }

    @CrossOrigin
    @PostMapping("/crawl/default")
    public Map<String, Object> crawlDefault() {
        var docs = crawlService.crawlDefault();
        return Map.of("count", docs.size());
    }

    @CrossOrigin
    @PostMapping("/crawl/urls")
    public Map<String, Object> crawlUrls(@RequestBody UrlList body) {
        List<String> urls = body == null || body.urls == null ? Collections.emptyList() : body.urls;
        var docs = crawlService.crawlUrls(urls);
        return Map.of("count", docs.size());
    }

    public static class DocPayload {
        public String title;
        public String url;
        public String content;
        public String getTitle() { return title; }
        public String getUrl() { return url; }
        public String getContent() { return content; }
        public void setTitle(String title) { this.title = title; }
        public void setUrl(String url) { this.url = url; }
        public void setContent(String content) { this.content = content; }
    }

    @CrossOrigin
    @PostMapping("/doc")
    public Map<String, Object> addDoc(@RequestBody DocPayload body) throws IOException {
        Doc d = new Doc(
                body.title == null ? "(未命名)" : body.title.trim(),
                body.url == null ? "" : body.url.trim(),
                body.content == null ? "" : body.content.trim()
        );
        indexService.indexDoc(d);
        return Map.of("ok", true, "id", d.getId());
    }
}
