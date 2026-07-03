/**
 * Diagon Correctness Validator
 *
 * Queries the Diagon Reuters index and exports exact hit counts and top-K doc IDs
 * for comparison with Lucene results.
 *
 * CRITICAL: Uses MMapDirectory for query phase (per CLAUDE.md Directory I/O Strategy).
 */

#include "diagon/index/DirectoryReader.h"
#include "diagon/search/BooleanQuery.h"
#include "diagon/search/IndexSearcher.h"
#include "diagon/search/TermQuery.h"
#include "diagon/store/MMapDirectory.h"

#include <algorithm>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <vector>

using namespace diagon;

// Standard 50-term list from CLAUDE.md
const std::vector<std::string> STANDARD_TERMS = {
    "market", "company", "stock", "trade", "price", "bank", "dollar", "oil", "export", "government",
    "share", "billion", "profit", "exchange", "interest", "economic", "report", "industry", "investment", "revenue",
    "million", "percent", "year", "said", "would", "new", "also", "last", "first", "group",
    "accord", "tax", "rate", "growth", "debt", "loss", "quarter", "month", "net", "income",
    "sales", "earnings", "bond", "foreign", "loan", "budget", "deficit", "surplus", "inflation", "central"
};

struct QueryResult {
    std::string name;
    int exactHits;
    std::vector<int> topDocIds;  // Top-10 doc IDs for result set comparison
};

std::unique_ptr<search::Query> buildOrQuery(const std::vector<std::string>& terms) {
    search::BooleanQuery::Builder builder;
    for (const auto& term : terms) {
        builder.add(std::make_shared<search::TermQuery>(search::Term("body", term)),
                   search::Occur::SHOULD);
    }
    return builder.build();
}

QueryResult runQuery(search::IndexSearcher& searcher, const std::string& name,
                    std::unique_ptr<search::Query> query) {
    QueryResult result;
    result.name = name;

    // Get exact hit count
    auto topDocs = searcher.search(*query, 10);
    result.exactHits = topDocs.totalHits.value;

    // Get top-10 doc IDs
    for (const auto& scoreDoc : topDocs.scoreDocs) {
        result.topDocIds.push_back(scoreDoc.doc);
    }

    // Print summary
    std::cout << std::left << std::setw(50) << name
              << " Hits: " << std::setw(5) << result.exactHits
              << "  Top-3 docs: [";
    for (size_t i = 0; i < std::min(size_t(3), result.topDocIds.size()); i++) {
        if (i > 0) std::cout << ", ";
        std::cout << result.topDocIds[i];
    }
    std::cout << "]\n";

    return result;
}

void writeResults(const std::vector<QueryResult>& results, const std::string& outputFile) {
    std::ofstream out(outputFile);
    if (!out) {
        throw std::runtime_error("Failed to open output file: " + outputFile);
    }

    out << "Diagon Correctness Validation Results\n";
    out << "=====================================\n\n";
    out << "Using exact hit counts from IndexSearcher.search()\n\n";

    for (const auto& result : results) {
        out << "Query: " << result.name << "\n";
        out << "Exact Hits: " << result.exactHits << "\n";
        out << "Top-10 Doc IDs: [";
        for (size_t i = 0; i < result.topDocIds.size(); i++) {
            if (i > 0) out << ", ";
            out << result.topDocIds[i];
        }
        out << "]\n\n";
    }

    out.close();
}

int main() {
    std::cout << "=========================================\n";
    std::cout << "Diagon Correctness Validator\n";
    std::cout << "=========================================\n\n";

    const std::string indexPath = "/tmp/diagon_reuters_index";
    const std::string outputFile = "/tmp/diagon_correctness_results.txt";

    std::cout << "Index path: " << indexPath << "\n";
    std::cout << "Using MMapDirectory for query phase\n\n";

    try {
        // CRITICAL: Use MMapDirectory for read-heavy workload (per CLAUDE.md)
        auto dir = store::MMapDirectory::open(indexPath);
        auto reader = index::DirectoryReader::open(*dir);
        auto searcher = std::make_unique<search::IndexSearcher>(*reader);

        std::cout << "Index opened: " << reader->numDocs() << " documents\n\n";

        std::vector<QueryResult> results;

        // Single-term queries
        std::cout << "=== Single-Term Queries ===\n";
        results.push_back(runQuery(*searcher, "Single term: 'dollar'",
            std::make_unique<search::TermQuery>(search::Term("body", "dollar"))));
        results.push_back(runQuery(*searcher, "Single term: 'oil'",
            std::make_unique<search::TermQuery>(search::Term("body", "oil"))));
        results.push_back(runQuery(*searcher, "Single term: 'trade'",
            std::make_unique<search::TermQuery>(search::Term("body", "trade"))));

        // Boolean AND (2-term)
        std::cout << "\n=== Boolean AND Queries ===\n";
        {
            search::BooleanQuery::Builder builder;
            builder.add(std::make_shared<search::TermQuery>(search::Term("body", "oil")),
                       search::Occur::MUST);
            builder.add(std::make_shared<search::TermQuery>(search::Term("body", "price")),
                       search::Occur::MUST);
            results.push_back(runQuery(*searcher, "Boolean AND: 'oil AND price'", builder.build()));
        }

        // Boolean OR queries with standard term list
        std::cout << "\n=== Boolean OR Queries (Standard Term List) ===\n";

        // OR-2
        results.push_back(runQuery(*searcher, "Boolean OR-2: first 2 terms",
            buildOrQuery(std::vector<std::string>(STANDARD_TERMS.begin(), STANDARD_TERMS.begin() + 2))));

        // OR-5
        results.push_back(runQuery(*searcher, "Boolean OR-5: first 5 terms",
            buildOrQuery(std::vector<std::string>(STANDARD_TERMS.begin(), STANDARD_TERMS.begin() + 5))));

        // OR-10
        results.push_back(runQuery(*searcher, "Boolean OR-10: first 10 terms",
            buildOrQuery(std::vector<std::string>(STANDARD_TERMS.begin(), STANDARD_TERMS.begin() + 10))));

        // OR-20
        results.push_back(runQuery(*searcher, "Boolean OR-20: first 20 terms",
            buildOrQuery(std::vector<std::string>(STANDARD_TERMS.begin(), STANDARD_TERMS.begin() + 20))));

        // OR-50
        results.push_back(runQuery(*searcher, "Boolean OR-50: all 50 terms",
            buildOrQuery(STANDARD_TERMS)));

        // Write results to file
        writeResults(results, outputFile);

        std::cout << "\n✓ Results written to: " << outputFile << "\n";

        return 0;

    } catch (const std::exception& e) {
        std::cerr << "ERROR: " << e.what() << "\n";
        return 1;
    }
}
