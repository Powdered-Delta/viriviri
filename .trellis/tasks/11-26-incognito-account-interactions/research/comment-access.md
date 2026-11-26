# Comment access during incognito browsing

The existing anonymous top-level list uses `/x/v2/reply/main` with a cursor.
The existing signed-in list uses `/x/v2/reply` with a page number, while thread
replies use `/x/v2/reply/reply`. Cursor and page-number pagination are different
contracts, as recorded in the [community API reference][comments]. Retry the
same endpoint and cursor with the saved cookie only after the user selects the
labeled account action in the affected comment list.

An anonymous comment read returning `-101` or an explicit read sign-in notice
can offer this action. Do not infer a login limit from the count, a plain end
cursor, network errors, or risk codes. The API tests use synthetic responses;
the exact production thresholds and actual account responses are unverified.

[comments]: https://incredibleworld.github.io/bilibili-API-collect/docs/comment/list.html
