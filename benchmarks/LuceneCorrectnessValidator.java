/**
 * Lucene Correctness Validator
 *
 * Queries the Lucene Reuters index using IndexSearcher.count() for exact hit counts
 * and exports top-K doc IDs for result set comparison.
 *
 * CRITICAL: Uses IndexSearcher.count(Query) for exact hit counts (not TopDocs.totalHits).
 * Per CLAUDE.md Hit Count section, TopDocs.totalHits is approximate since Lucene 8.0.
 */

import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.Term;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.*;
import org.apache.lucene.store.FSDirectory;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class LuceneCorrectnessValidator {

    private static final String INDEX_PATH = "/home/ubuntu/opensearch_warmroom/lucene/lucene/benchmark/work/lucene_reuters_index";
    private static final String OUTPUT_FILE = "/tmp/lucene_correctness_results.txt";

    // Standard 50-term list from CLAUDE.md
    private static final String[] STANDARD_TERMS = {
        "market", "company", "stock", "trade", "price", "bank", "dollar", "oil", "export", "government",
        "share", "billion", "profit", "exchange", "interest", "economic", "report", "industry", "investment", "revenue",
        "million", "percent", "year", "said", "would", "new", "also", "last", "first", "group",
        "accord", "tax", "rate", "growth", "debt", "loss", "quarter", "month", "net", "income",
        "sales", "earnings", "bond", "foreign", "loan", "budget", "deficit", "surplus", "inflation", "central"
    };

    static class QueryResult {
        String name;
        int exactHits;
        int[] topDocIds;  // Top-10 doc IDs for result set comparison

        QueryResult(String name, int exactHits, int[] topDocIds) {
            this.name = name;
            this.exactHits = exactHits;
            this.topDocIds = topDocIds;
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=========================================");
        System.out.println("Lucene Correctness Validator");
        System.out.println("=========================================\n");

        System.out.println("Index path: " + INDEX_PATH);
        System.out.println("Using IndexSearcher.count() for exact hit counts");
        System.out.println("(NOT TopDocs.totalHits which is approximate)\n");

        FSDirectory directory = FSDirectory.open(Paths.get(INDEX_PATH));
        DirectoryReader reader = DirectoryReader.open(directory);
        IndexSearcher searcher = new IndexSearcher(reader);

        System.out.println("Index opened: " + reader.numDocs() + " documents\n");

        List<QueryResult> results = new ArrayList<>();

        // Single-term queries
        System.out.println("=== Single-Term Queries ===");
        results.add(runQuery(searcher, "Single term: 'dollar'",
            new TermQuery(new Term("body", "dollar"))));
        results.add(runQuery(searcher, "Single term: 'oil'",
            new TermQuery(new Term("body", "oil"))));
        results.add(runQuery(searcher, "Single term: 'trade'",
            new TermQuery(new Term("body", "trade"))));

        // Boolean AND (2-term)
        System.out.println("\n=== Boolean AND Queries ===");
        BooleanQuery.Builder andBuilder = new BooleanQuery.Builder();
        andBuilder.add(new TermQuery(new Term("body", "oil")), BooleanClause.Occur.MUST);
        andBuilder.add(new TermQuery(new Term("body", "price")), BooleanClause.Occur.MUST);
        results.add(runQuery(searcher, "Boolean AND: 'oil AND price'", andBuilder.build()));

        // Boolean OR queries with standard term list
        System.out.println("\n=== Boolean OR Queries (Standard Term List) ===");

        // OR-2
        results.add(runQuery(searcher, "Boolean OR-2: first 2 terms",
            buildOrQuery(Arrays.copyOfRange(STANDARD_TERMS, 0, 2))));

        // OR-5
        results.add(runQuery(searcher, "Boolean OR-5: first 5 terms",
            buildOrQuery(Arrays.copyOfRange(STANDARD_TERMS, 0, 5))));

        // OR-10
        results.add(runQuery(searcher, "Boolean OR-10: first 10 terms",
            buildOrQuery(Arrays.copyOfRange(STANDARD_TERMS, 0, 10))));

        // OR-20
        results.add(runQuery(searcher, "Boolean OR-20: first 20 terms",
            buildOrQuery(Arrays.copyOfRange(STANDARD_TERMS, 0, 20))));

        // OR-50
        results.add(runQuery(searcher, "Boolean OR-50: all 50 terms",
            buildOrQuery(STANDARD_TERMS)));

        // Write results to file
        writeResults(results);

        reader.close();
        directory.close();

        System.out.println("\n✓ Results written to: " + OUTPUT_FILE);
    }

    private static BooleanQuery buildOrQuery(String[] terms) {
        BooleanQuery.Builder builder = new BooleanQuery.Builder();
        for (String term : terms) {
            builder.add(new TermQuery(new Term("body", term)), BooleanClause.Occur.SHOULD);
        }
        return builder.build();
    }

    private static QueryResult runQuery(IndexSearcher searcher, String name, Query query) throws Exception {
        // CRITICAL: Use IndexSearcher.count() for exact hit count
        // NOT TopDocs.totalHits which is approximate (LUCENE-8060)
        int exactHits = searcher.count(query);

        // Get top-10 doc IDs for result set comparison
        TopDocs topDocs = searcher.search(query, 10);
        int[] topDocIds = new int[topDocs.scoreDocs.length];
        for (int i = 0; i < topDocs.scoreDocs.length; i++) {
            topDocIds[i] = topDocs.scoreDocs[i].doc;
        }

        System.out.println(String.format("%-50s Hits: %5d  Top-3 docs: %s",
            name, exactHits,
            Arrays.toString(Arrays.copyOf(topDocIds, Math.min(3, topDocIds.length)))));

        return new QueryResult(name, exactHits, topDocIds);
    }

    private static void writeResults(List<QueryResult> results) throws Exception {
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(OUTPUT_FILE))) {
            writer.write("Lucene Correctness Validation Results\n");
            writer.write("=====================================\n\n");
            writer.write("Using IndexSearcher.count() for exact hit counts\n\n");

            for (QueryResult result : results) {
                writer.write(String.format("Query: %s\n", result.name));
                writer.write(String.format("Exact Hits: %d\n", result.exactHits));
                writer.write(String.format("Top-10 Doc IDs: %s\n", Arrays.toString(result.topDocIds)));
                writer.write("\n");
            }
        }
    }
}
