# 3T Coffee interface guidelines

## Existing visual system

- Keep the existing Ant Design theme, Vietnamese typography and coffee-red accent (`--coffee`).
- Admin screens use a compact action/filter toolbar and data list. Page headings remain available to screen readers with `sr-only`; avoid large visible introduction blocks.
- Sidebar navigation contains the admin functions, readable icons and labels; no trailing chevrons or welcome/footer decoration.
- Search updates after 300 ms, returns to the first page when its query changes, and offers a clear action. Do not add a separate keyword-search button.
- Lists expose pagination and total count even for one page. Long content wraps; all actions remain reachable without horizontal scrolling.

## Knowledge document management

- One primary upload action; refresh and retrieval testing are secondary actions in the same toolbar.
- Status uses both text and color: queued, processing, ready, failed, deleting. A document is ready only when indexing succeeds.
- File selection supports PDF, DOCX, TXT and Markdown, with a visible 10 MB limit. Upload/edit forms show inline failures and preserve values when submission fails.
- Metadata edits explicitly mention reindexing in the save action. Deletion requires confirmation describing removal of the file and vectors.
- Show only configuration presence, never credential fields or secret values.
- Table becomes a vertical document list below 768 px, preserving filename, status, chunk count, date and all actions. Mobile touch targets are at least 44 px.
- Icon buttons need accessible labels and tooltips. Keep keyboard focus indicators; use semantic labels for form fields.
- Retrieval tests run on explicit submit to avoid embedding calls on every keystroke. Results show source title, filename, chunk and excerpt; these are retrieval results rather than generated answers.
- Background list polling runs only while visible records are processing or a retryable read failed. Serialize reads and discard results after route/account changes.
