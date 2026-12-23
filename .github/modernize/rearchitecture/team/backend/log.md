## [geo-jurisdiction-port] Geographic and jurisdiction helpers
- Codebase/domain discoveries: The effective Python map contains 73 district lookup entries (the 64 districts plus spelling aliases) and 672 thana entries; keep insertion order because first-match fuzzy resolution depends on it.
- Wrong assumptions and corrections: Suitability crime categories are compared as uppercase strings; lowercasing the category terms in Java prevented specialization scoring and was corrected.
- Debugging dead-ends and what worked: A full Maven compile is blocked by unrelated truncated service sources. Compiling only the changed service classes with Java 25, then running the focused Maven tests with main compilation skipped, verified the implementation without editing out-of-scope files.
- Techniques/patterns worth reusing: Store the Python coordinate dictionaries as ordered JSON and load them once into immutable maps; keep `Coordinates` nested in `GeocodingService` for compatibility with the controller-facing type.
- Learnings consumed: []
