package org.ridesketch.service;

import jakarta.annotation.PreDestroy;
import org.apache.lucene.analysis.cjk.CJKAnalyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.search.similarities.BM25Similarity;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.util.QueryBuilder;
import org.ridesketch.common.BusinessException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** One immutable guide section per document. Index only packaged, public content. */
@Service
public class GuideSearch {
    public record Passage(String title, String text) {}

    private final CJKAnalyzer analyzer = new CJKAnalyzer();
    private final ByteBuffersDirectory directory = new ByteBuffersDirectory();
    private final IndexSearcher searcher;

    public GuideSearch() throws IOException {
        String guide = new ClassPathResource("guide.md").getContentAsString(StandardCharsets.UTF_8);
        try (var writer = new IndexWriter(directory, new IndexWriterConfig(analyzer))) {
            for (String section : guide.split("(?m)^## ")) {
                if (section.isBlank()) continue;
                String[] parts = section.strip().split("\\R", 2);
                var doc = new Document();
                doc.add(new TextField("title", parts[0], Field.Store.YES));
                doc.add(new TextField("text", parts[1].strip(), Field.Store.YES));
                writer.addDocument(doc);
            }
        }
        searcher = new IndexSearcher(DirectoryReader.open(directory));
        searcher.setSimilarity(new BM25Similarity());
    }

    public List<Passage> search(String query) throws IOException {
        if (query.isBlank() || query.length() > 120) throw new BusinessException("查询须为 1 到 120 个字符");
        // Analyze user text as plain terms, never interpret Lucene query syntax.
        var builder = new QueryBuilder(analyzer);
        Query title = builder.createBooleanQuery("title", query);
        if (title == null) return List.of();
        Query terms = new BooleanQuery.Builder()
                .add(new BoostQuery(title, 2f), BooleanClause.Occur.SHOULD)
                .add(builder.createBooleanQuery("text", query), BooleanClause.Occur.SHOULD)
                .build();
        var hits = new ArrayList<Passage>();
        var stored = searcher.storedFields();
        for (var hit : searcher.search(terms, 2).scoreDocs) {
            var doc = stored.document(hit.doc);
            hits.add(new Passage(doc.get("title"), doc.get("text")));
        }
        return hits;
    }

    @PreDestroy
    void close() throws IOException {
        searcher.getIndexReader().close();
        directory.close();
        analyzer.close();
    }
}
