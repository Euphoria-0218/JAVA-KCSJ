package org.example.fluqa.service;

import org.example.fluqa.model.Doc;
import org.example.fluqa.util.TextUtils;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.cn.smart.SmartChineseAnalyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.*;
import org.apache.lucene.search.BooleanClause.Occur;
import org.apache.lucene.search.highlight.*;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

@Service
public class IndexService {

    @Value("${fluqa.index.dir:./data/index}")
    private String indexDir;

    // 切片参数
    @Value("${fluqa.index.chunkSize:600}")
    private int chunkSize;

    @Value("${fluqa.index.chunkOverlap:120}")
    private int chunkOverlap;

    // 检索参数
    @Value("${fluqa.search.minimumShouldMatch:70%}")
    private String minimumShouldMatch;

    @Value("${fluqa.search.defaultOperator:AND}")
    private String defaultOperator;

    private Directory directory;
    private Analyzer analyzer;

    @PostConstruct
    public void init() throws IOException {
        directory = FSDirectory.open(Path.of(indexDir));
        analyzer = new SmartChineseAnalyzer();
        try (IndexWriter writer = new IndexWriter(directory, new IndexWriterConfig(analyzer))) {
            writer.commit();
        }
    }

    private synchronized IndexWriter newWriter() throws IOException {
        IndexWriterConfig config = new IndexWriterConfig(analyzer);
        config.setOpenMode(IndexWriterConfig.OpenMode.CREATE_OR_APPEND);
        return new IndexWriter(directory, config);
    }

    public synchronized void indexDoc(Doc doc) throws IOException {
        try (IndexWriter writer = newWriter()) {
            String baseKey = uniqueKey(doc);

            // 先删掉旧的同一文档（避免反复切片产生残留）
            writer.deleteDocuments(new Term("docKey", baseKey));

            List<String> chunks = chunk(doc.getContent(), Math.max(200, chunkSize), Math.max(0, chunkOverlap));
            if (chunks.isEmpty()) {
                Document d = toDocument(doc, baseKey, 0, doc.getContent());
                writer.updateDocument(new Term("uid", baseKey + "#0"), d);
            } else {
                for (int i = 0; i < chunks.size(); i++) {
                    Document d = toDocument(doc, baseKey, i, chunks.get(i));
                    writer.updateDocument(new Term("uid", baseKey + "#" + i), d);
                }
            }
            writer.commit();
        }
    }

    public synchronized void indexDocs(List<Doc> docs) throws IOException {
        try (IndexWriter writer = newWriter()) {
            for (Doc doc : docs) {
                String baseKey = uniqueKey(doc);
                writer.deleteDocuments(new Term("docKey", baseKey));
                List<String> chunks = chunk(doc.getContent(), Math.max(200, chunkSize), Math.max(0, chunkOverlap));
                if (chunks.isEmpty()) {
                    writer.updateDocument(new Term("uid", baseKey + "#0"), toDocument(doc, baseKey, 0, doc.getContent()));
                } else {
                    for (int i = 0; i < chunks.size(); i++) {
                        writer.updateDocument(new Term("uid", baseKey + "#" + i), toDocument(doc, baseKey, i, chunks.get(i)));
                    }
                }
            }
            writer.commit();
        }
    }

    private String uniqueKey(Doc doc) {
        return (doc.getUrl() != null && !doc.getUrl().isEmpty()) ? doc.getUrl() : doc.getId();
    }

    private Document toDocument(Doc doc, String baseKey, int chunkId, String chunkContent) {
        Document d = new Document();
        d.add(new StringField("uid", baseKey + "#" + chunkId, Field.Store.YES));
        d.add(new StringField("docKey", baseKey, Field.Store.NO)); // 用于删除整篇
        d.add(new StringField("id", doc.getId(), Field.Store.YES));
        d.add(new StringField("url", doc.getUrl() == null ? "" : doc.getUrl(), Field.Store.YES));
        d.add(new StoredField("chunkId", chunkId));
        d.add(new TextField("title", doc.getTitle() == null ? "" : doc.getTitle(), Field.Store.YES));
        d.add(new TextField("content", chunkContent == null ? "" : chunkContent, Field.Store.YES));
        if (doc.getCrawledAt() != null) {
            d.add(new LongPoint("crawledAt", doc.getCrawledAt().toEpochMilli()));
            d.add(new StoredField("crawledAtStored", doc.getCrawledAt().toEpochMilli()));
        }
        return d;
    }

    private List<String> chunk(String text, int size, int overlap) {
        List<String> list = new ArrayList<>();
        if (text == null) return list;
        String s = text.trim();
        if (s.isEmpty()) return list;

        int n = s.length();
        int step = Math.max(1, size - overlap);
        for (int start = 0; start < n; start += step) {
            int end = Math.min(n, start + size);
            String piece = s.substring(start, end);
            // 丢弃过短片段
            if (piece.trim().length() < 150 && end < n) continue;
            list.add(piece);
            if (end >= n) break;
        }
        return list;
    }

    public static class SearchHit {
        public String title;
        public String url;
        public String content;
        public float score;
        public String snippet;
    }

    public List<SearchHit> search(String queryText, int topK) throws Exception {
        List<SearchHit> result = new ArrayList<>();
        try (DirectoryReader reader = DirectoryReader.open(directory)) {
            IndexSearcher searcher = new IndexSearcher(reader);

            String[] fields = new String[]{"title", "content"};
            Map<String, Float> boosts = Map.of("title", 2.0f, "content", 1.0f);
            MultiFieldQueryParser parser = new MultiFieldQueryParser(fields, analyzer, boosts);

            // 更严格的匹配策略
            parser.setDefaultOperator(
                    "AND".equalsIgnoreCase(defaultOperator) ? QueryParser.Operator.AND : QueryParser.Operator.OR
            );
            // 注意：某些 Lucene 版本没有 setMinimumShouldMatch 方法，改为解析后手动设置
            Query query = parser.parse(queryText);
            query = applyMinShouldMatchIfPossible(query, minimumShouldMatch);

            TopDocs topDocs = searcher.search(query, Math.max(topK, 1));
            Highlighter highlighter = buildHighlighter(query);

            for (ScoreDoc sd : topDocs.scoreDocs) {
                Document d = searcher.doc(sd.doc);
                SearchHit hit = new SearchHit();
                hit.title = d.get("title");
                hit.url = d.get("url");
                hit.content = d.get("content");
                hit.score = sd.score;

                String best = bestFragment(highlighter, d, "content");
                if (best == null || best.isEmpty()) {
                    List<String> sentences = TextUtils.splitSentences(d.get("content"));
                    best = sentences.isEmpty() ? "" : TextUtils.truncate(sentences.get(0), 240);
                }
                hit.snippet = best;
                result.add(hit);
            }
        }
        return result;
    }

    // 将百分比/整数形式的最小匹配应用到顶层 BooleanQuery 的 SHOULD 条款上
    private Query applyMinShouldMatchIfPossible(Query q, String msmText) {
        if (!(q instanceof BooleanQuery) || msmText == null || msmText.isBlank()) return q;
        BooleanQuery bq = (BooleanQuery) q;
        int shouldCount = 0;
        for (BooleanClause c : bq.clauses()) {
            if (c.getOccur() == Occur.SHOULD) shouldCount++;
        }
        if (shouldCount <= 0) return q;

        int msm = computeMinShouldMatch(msmText, shouldCount);
        if (msm <= 0) return q;

        BooleanQuery.Builder nb = new BooleanQuery.Builder();
        for (BooleanClause c : bq.clauses()) {
            nb.add(c);
        }
        nb.setMinimumNumberShouldMatch(msm);
        return nb.build();
    }

    // 解析 "70%" 或 "2" 这类配置，返回至少匹配的 SHOULD 子句个数
    private int computeMinShouldMatch(String msm, int shouldCount) {
        try {
            String s = msm.trim();
            if (s.endsWith("%")) {
                double pct = Double.parseDouble(s.substring(0, s.length() - 1));
                if (pct <= 0) return 0;
                if (pct >= 100) return shouldCount;
                return Math.max(1, (int) Math.ceil((pct / 100.0) * shouldCount));
            } else {
                int k = Integer.parseInt(s);
                if (k <= 0) return 0;
                return Math.min(k, shouldCount);
            }
        } catch (Exception ignore) {
            return 0;
        }
    }

    private Highlighter buildHighlighter(Query query) {
        QueryScorer scorer = new QueryScorer(query, "content");
        SimpleHTMLFormatter formatter = new SimpleHTMLFormatter("<mark>", "</mark>");
        Highlighter highlighter = new Highlighter(formatter, scorer);
        highlighter.setTextFragmenter(new SimpleSpanFragmenter(scorer, 150));
        return highlighter;
    }

    private String bestFragment(Highlighter highlighter, Document d, String field) throws IOException, InvalidTokenOffsetsException {
        String content = d.get(field);
        if (content == null) return null;
        return highlighter.getBestFragment(analyzer, field, content);
    }
}
