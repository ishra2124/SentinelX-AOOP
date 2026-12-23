# Geographic Resource-Backed Services

Use ordered JSON resources for large, exact Python coordinate dictionaries and expose typed records from Spring service APIs.

## What Happened

For SentinelX task `geo-jurisdiction-port`, the Python source held 73 effective district lookup keys (including aliases) and 672 thana keys. Converting the Python literals to ordered JSON and checking full key/value equality preserved exact lookup data and insertion-sensitive first-match behavior. The controller-facing coordinate record is nested as `GeocodingService.Coordinates`. A target-model caveat was found: `SOSRequest.getAssignedStation()` synthesizes a fallback value when no raw assignment exists.

## Takeaway

When porting dictionary-based geographic behavior, parse the literal source and verify the full mapping rather than manually transcribing or sampling it. Preserve insertion order where algorithms return the first fuzzy match. Check entity getter behavior against source model fields before treating a getter as a raw persisted value.

## History
- 2026-12-23 (SentinelX/geo-jurisdiction-port): initial
