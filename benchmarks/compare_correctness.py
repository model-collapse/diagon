#!/usr/bin/env python3
"""
Compare Diagon vs Lucene correctness validation results
"""

import sys

def parse_results(filename):
    """Parse validation results file"""
    results = {}
    with open(filename, 'r') as f:
        lines = f.readlines()

    i = 0
    while i < len(lines):
        line = lines[i].strip()
        if line.startswith("Query:"):
            query_name = line.split("Query:", 1)[1].strip()
            i += 1

            # Read exact hits
            if i < len(lines) and lines[i].startswith("Exact Hits:"):
                exact_hits = int(lines[i].split(":", 1)[1].strip())
                i += 1

                # Read top doc IDs
                if i < len(lines) and lines[i].startswith("Top-10 Doc IDs:"):
                    doc_ids_str = lines[i].split(":", 1)[1].strip()
                    # Parse [1, 2, 3] format
                    doc_ids_str = doc_ids_str.strip("[]")
                    doc_ids = [int(x.strip()) for x in doc_ids_str.split(",") if x.strip()]

                    results[query_name] = {
                        'hits': exact_hits,
                        'top_docs': doc_ids
                    }
                    i += 1
                else:
                    i += 1
            else:
                i += 1
        else:
            i += 1

    return results

def compare_results(diagon_file, lucene_file):
    """Compare results and report discrepancies"""
    diagon = parse_results(diagon_file)
    lucene = parse_results(lucene_file)

    print("=" * 80)
    print("CORRECTNESS COMPARISON: Diagon vs Lucene")
    print("=" * 80)
    print()

    # Check queries in both
    all_queries = sorted(set(diagon.keys()) | set(lucene.keys()))

    mismatches = []
    matches = []

    for query in all_queries:
        d_result = diagon.get(query)
        l_result = lucene.get(query)

        if d_result is None:
            print(f"❌ MISSING IN DIAGON: {query}")
            mismatches.append(query)
            continue

        if l_result is None:
            print(f"❌ MISSING IN LUCENE: {query}")
            mismatches.append(query)
            continue

        # Compare hit counts
        d_hits = d_result['hits']
        l_hits = l_result['hits']

        if d_hits != l_hits:
            diff_pct = abs(d_hits - l_hits) / l_hits * 100 if l_hits > 0 else float('inf')
            print(f"❌ HIT COUNT MISMATCH: {query}")
            print(f"   Diagon: {d_hits:5d} hits")
            print(f"   Lucene: {l_hits:5d} hits")
            print(f"   Difference: {d_hits - l_hits:+6d} ({diff_pct:+.1f}%)")
            print()
            mismatches.append(query)
        else:
            # Check top doc IDs (at least top-3 should match)
            d_top3 = set(d_result['top_docs'][:3])
            l_top3 = set(l_result['top_docs'][:3])
            overlap = len(d_top3 & l_top3)

            if overlap == 0 and d_hits > 0:
                print(f"⚠️  TOP DOCS DIFFER (hit count matches): {query}")
                print(f"   Diagon top-3: {d_result['top_docs'][:3]}")
                print(f"   Lucene top-3: {l_result['top_docs'][:3]}")
                print()
                mismatches.append(query)
            else:
                matches.append(query)

    print()
    print("=" * 80)
    print("SUMMARY")
    print("=" * 80)
    print(f"Total queries tested: {len(all_queries)}")
    print(f"✅ Matches: {len(matches)}")
    print(f"❌ Mismatches: {len(mismatches)}")

    if mismatches:
        print()
        print("CORRECTNESS BUGS FOUND:")
        for i, query in enumerate(mismatches, 1):
            print(f"  {i}. {query}")

    return len(mismatches) == 0

if __name__ == "__main__":
    diagon_file = "/tmp/diagon_correctness_results.txt"
    lucene_file = "/tmp/lucene_correctness_results.txt"

    success = compare_results(diagon_file, lucene_file)
    sys.exit(0 if success else 1)
