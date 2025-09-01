package org.example.fluqa.model;

import java.time.Instant;
import java.util.UUID;

public class Doc {
    private String id;
    private String title;
    private String url;
    private String content;
    private Instant crawledAt;

    public Doc() {
        this.id = UUID.randomUUID().toString();
        this.crawledAt = Instant.now();
    }

    public Doc(String title, String url, String content) {
        this();
        this.title = title;
        this.url = url;
        this.content = content;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public Instant getCrawledAt() { return crawledAt; }
    public void setCrawledAt(Instant crawledAt) { this.crawledAt = crawledAt; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}