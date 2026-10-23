# Implementation and static acceptance

The coherent slice adds protocol-only immutable auth snapshot/revision + scoped
CSRF lookup, matching view aid/copyright, relation/folder/comment HTTP reads and
explicit cookie-authenticated mutations. All new requests use captured original
session credentials; no access-key exchange or account protocol rewrite.

State owns bounded current comments (rolling100 + parent snapshot), folders500,
exact failed pagination, draft/selection identity, host+window+mode lease, and
pending/unknown ledger32 with refusal instead of eviction. Unknown coin/comment
requires fresh read plus explicit acknowledgment, never an automatic duplicate.

Both hosts use EngagementEntry and EngagementScreen. Detail footer opens actual
comments in existing center panel. Overlay closes preserve profile playback return
and PlayerSession; host handoff restores overlay and measured scroll. No new scene
objects, registrations or video surfaces. Docs and frontend spec are synchronized.

Line-ending preflight: all edited existing Kotlin sources had LF only; preserved.
UI structure doc and frontend index inspected before edits. New UTF-8 files use LF.

Static reference review only. No tests added/run, no device operations, no real
interaction POSTs, no app launch. Main owns Windows -SkipTests build, independent
review, commit, artifact archive, SHA-256 and manual checklist. Build and hardware
acceptance remain separate. Protocol HTTP compatibility, authentication/risk,
moderation and real host transitions await owner manual acceptance.
