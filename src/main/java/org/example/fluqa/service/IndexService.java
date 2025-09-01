package org.example.fluqa.service;

import org.example.fluqa.model.Doc;
import org.example.fluqa.util.TextUtils;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.cn.smart.SmartChineseAnalyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.search.*;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apache.lucene.search.highlight.*;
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

    private Directory directory;
    private Analyzer analyzer;

    @PostConstruct
    public void init() throws IOException {
        directory = FSDirectory.open(Path.of(indexDir));
        analyzer = new SmartChineseAnalyzer();
        // 初始化空索引（如不存在）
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
            Document d = toDocument(doc);
            // 使用 URL 作为唯一键（如无 URL，则使用 id）
            Term idTerm = new Term("uid", uniqueKey(doc));
            writer.updateDocument(idTerm, d);
            writer.commit();
        }
    }

    public synchronized void indexDocs(List<Doc> docs) throws IOException {
        try (IndexWriter writer = newWriter()) {
            for (Doc doc : docs) {
                Document d = toDocument(doc);
                writer.updateDocument(new Term("uid", uniqueKey(doc)), d);
            }
            writer.commit();
        }
    }

    private String uniqueKey(Doc doc) {
        return (doc.getUrl() != null && !doc.getUrl().isEmpty()) ? doc.getUrl() : doc.getId();
    }

    private Document toDocument(Doc doc) {
        Document d = new Document();
        d.add(new StringField("uid", uniqueKey(doc), Field.Store.YES));
        d.add(new StringField("id", doc.getId(), Field.Store.YES));
        d.add(new StringField("url", doc.getUrl() == null ? "" : doc.getUrl(), Field.Store.YES));
        d.add(new TextField("title", doc.getTitle() == null ? "" : doc.getTitle(), Field.Store.YES));
        // 内容同时存储，便于摘要与客户端展示
        d.add(new TextField("content", doc.getContent() == null ? "" : doc.getContent(), Field.Store.YES));
        if (doc.getCrawledAt() != null) {
            d.add(new LongPoint("crawledAt", doc.getCrawledAt().toEpochMilli()));
            d.add(new StoredField("crawledAtStored", doc.getCrawledAt().toEpochMilli()));
        }
        return d;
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

            Query query = parser.parse(queryText);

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
