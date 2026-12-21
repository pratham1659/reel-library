# Reel Library — Folders, Multi-Tag Search & Static State Handoff

> **Branch**: `release/v1.2.8` (tag `v1.2.8`)  
> **Status**: **RELEASED & INSTALLED (`v1.2.8`, `versionCode=10`)**. All **71/71** unit tests passed, `lintVitalRelease` passed, R8-minified signed APK (including API rate-limit & cost optimizations) installed on `SM-S942B` preserving existing data, and published to GitHub Release `v1.2.8`. SHA-256: `1c654e41a8f4f50f4f1ecf6cf65d4e55d080865116115a26f16cd83e65788dc1`.  
> **Guardrail reminder**: See [AGENTS.md](AGENTS.md) — **DO NOT modify** the finalized app icon, favicon, logo SVGs, or brand colors (`#F03850` → `#C81466`).

---

## 1. Original User Requirements & Approved Decisions

The user asked to update Reel Library to manage a **386+ reel library** more effectively:

1. **Folders on the Home screen**
   - Organize saved reels into folders with **clean, general, recognizable tags** assigned to each folder (avoiding unusual/niche tag explosion).
   - **Approved starter set (10 folders)**:
     1. `AI & Tech` — `AI, Tech, Tools, Automation, Apps, Tips`
     2. `Coding & Dev` — `Coding, Programming, WebDev, Mobile, Data, Tutorial`
     3. `Career & Finance` — `Career, Finance, Investing, Money, Jobs, Interview`
     4. `Business & Marketing` — `Business, Marketing, Startup, Sales, Branding, Growth`
     5. `Design & Creative` — `Design, UIUX, VideoEditing, Photography, Art, Animation`
     6. `Productivity & Learning` — `Productivity, Learning, Books, Study, Habits, Mindset`
     7. `Health & Fitness` — `Fitness, Workout, Health, Nutrition, Wellness, Sleep`
     8. `Food & Travel` — `Food, Recipe, Cooking, Travel, Places, Lifestyle`
     9. `Content & Entertainment` (`isContentFolder = true`, `isDefault = true`) — `Content, Entertainment, Inspiration, Visual, Music, Meme`
     10. `Inbox` (`isDefault = true`) — `General, Saved`
   - Users can **create, edit (name, icon, color, assigned tags, content-folder toggle), and delete** custom folders (deleting a custom folder reassigns its reels to `Inbox`; default `Inbox` and `Content & Entertainment` folders are protected from deletion).
   - **Home layout decision**: Horizontal scrollable folder cards row at the top of Home (shows icon, name, reel count, plus `+ New`; long-press any folder to edit/delete).
   - **Auto-routing decision**:
     - Existing 386 reels are **auto-sorted locally on startup** using weighted folder tag + keyword matching (**instant, 0 API tokens**).
     - Newly shared/ingested reels are **auto-routed via AI** (`suggested_folder` + canonical tags preferred) with deterministic local fallback.
     - **`Content`-status reels (`ReelCategory.CONTENT`) strictly route to content-related folders** (`isContentFolder = true`) unless the user manually moves them.
     - Users can **move any reel between folders** anytime (from Reel Detail or batch move in Selection Mode). Manual moves set `isFolderManual = true` so auto-routing never overwrites them.

2. **Multi-tag selection in search (AI & non-AI)**
   - Users can select **multiple tags** simultaneously in **both AI search and standard (non-AI) search**.
   - **Match mode decision**: Defaults to **`ANY` (OR)** with a quick **`Match: ANY / ALL`** toggle chip shown whenever 2+ tags are selected.
   - Standard search offers folder canonical tags + popular vault tags (`count >= 2`). AI search boosts contextual tags from matching reels and folder canonical tags while keeping already-selected tags visible at the front.

3. **Processing tag in top-right corner of cards**
   - Root cause found:
     - `RecallStatusPill` previously showed `Queued` / `Extracting` / `Transcribing` / `Summarizing` with tiny `13.dp` / `7.sp` styling.
     - `reprocessReel()` and `retryAudioTranscription()` only toggled in-memory maps (`isRetryingMap`, `isTranscribingAudioMap`) that home cards did not observe.
   - Fix applied:
     - Added `activeProcessingIds: StateFlow<Set<Long>>` on `VaultViewModel` and `LocalActiveProcessingIds` CompositionLocal in `VaultScreen.kt`.
     - `RecallStatusPill` now shows a prominent **`Processing`** pill with a spinning `CircularProgressIndicator` (`17.dp` height, `8.5.sp` bold) whenever `reel.id in LocalActiveProcessingIds.current` OR `status in [QUEUED, EXTRACTING, TRANSCRIBING, SUMMARIZING]`.

4. **Remove `"Audio Not Available"` tag from UI (keep backend classification)**
   - `ReelCategory.AUDIO_UNAVAILABLE` remains untouched in `ReelClassifier`.
   - `RecallStatusPill` now renders **`Ready`** (green pill) instead of `"Audio Not Available"`.
   - `KnowledgeDrawer` removed the `"Audio Not Available"` filter chip and folded its count into `"Ready"` so drawer counts match feed badges.
   - `FullTranscriptDialog` and `ReelDetailScreen` transcript box changed `"Audio Not Available"` headers to `"Transcript Unavailable"`.

5. **Static / persistent Home & Drawer state across navigation**
   - Root causes found:
     - `gridState` and `listState` were recreated inside the `else` branch of `if (selectedReelIdForDetail != null)`, losing scroll position when returning from Detail.
     - `visibleItemsCount` reset to `24` whenever `rawReelsFlow` emitted (including background DB updates or note/tag edits).
     - `BackHandler(enabled = isSearchActive)` cleared `searchQuery` when pressed.
     - `KnowledgeDrawerContent` stored search/filter/sort in local `remember` state.
   - Fixes applied:
     - Saved `savedGridScrollIndex`, `savedGridScrollOffset`, `savedListScrollIndex`, `savedListScrollOffset` in `VaultViewModel` via `DisposableEffect` and passed them as initial scroll state on return.
     - Pagination resets **only** when actual filter/search/sort criteria change (`searchQuery`, `orderBy`, `sortDirection`, `groupBy`, `selectedTags`, `tagMatchMode`, `selectedFolderId`, `selectedSource`).
     - `BackHandler` guards now check `selectedReelIdForDetail == null`, and collapsing search no longer clears state while navigating into/out of detail.
     - Drawer search, filter, sort, and expand states are now backed by `VaultViewModel` (`drawerSearchQuery`, `drawerIsSearchExpanded`, `drawerIsFilterRowVisible`, `drawerSelectedFilter`, `drawerSortOrder`, `drawerIsCategoryExpanded`).

6. **Skipped / deferred optional items**
   - The user skipped the optional multi-select question (Star/Pin important reels, Quick Has Notes/Actionable filters, Last Viewed, Importance Priority). Do **not** add unrequested extra features unless the user asks later.

---

## 2. File-by-File Summary of Changes

### New Files
| File | Purpose |
|---|---|
| `app/src/main/java/com/reel_library/app/data/model/FolderEntity.kt` | Room `@Entity(tableName = "folders")` with unique `name` index, `iconKey`, `colorHex`, `tagsJson`, `isContentFolder`, `isDefault`, `sortOrder`, `createdAt`. |
| `app/src/main/java/com/reel_library/app/data/local/FolderDao.kt` | CRUD queries (`getAllFolders`, `getAllFoldersSync`, `findByName`, `getDefaultContentFolder`, `count`, `insert`, `insertAll`, `update`, `deleteById`). |
| `app/src/main/java/com/reel_library/app/data/model/FolderDefaults.kt` | 10 curated starter folders (`STARTER_FOLDERS`), icon/color palettes, `KEYWORD_HINTS`, `FolderAutoRouter.resolveFolderId(...)`, and `FolderAutoRouter.normalizeTags(...)`. |
| `app/src/main/java/com/reel_library/app/ui/screens/vault/components/FolderComponents.kt` | `folderIconFor`, `parseFolderColor`, `HomeFoldersRow`, `FolderEditorDialog`, `MoveToFolderDialog`. |
| `app/src/test/java/com/reel_library/app/data/model/FolderAndMultiTagTest.kt` | Unit tests covering starter folders, Content-status routing, AI `suggested_folder`, local keyword/tag auto-routing, canonical tag normalization, and multi-tag `ANY`/`ALL` search. |

### Modified Files
| File | Key Changes |
|---|---|
| `app/src/main/java/com/reel_library/app/data/model/ReelEntity.kt` | Added `folderId: Long? = null` (indexed) & `isFolderManual: Boolean = false` on `ReelEntity`; `suggested_folder: String? = null` on `ReelSummary`; bumped `ReelLibraryExport.version` to `2` with `folders: List<FolderEntity> = emptyList()`. |
| `app/src/main/java/com/reel_library/app/data/local/AppDatabase.kt` | Bumped Room version `6 → 7`, registered `FolderEntity`, exposed `folderDao()`, added `MIGRATION_6_7`. |
| `app/src/main/java/com/reel_library/app/data/local/ReelDao.kt` | Added `updateFolder(id, folderId, isManual)` and `reassignReelsToFolder(sourceFolderId, targetFolderId)`. |
| `app/src/main/java/com/reel_library/app/data/model/ReelClassification.kt` | Added `TagMatchMode` (`ANY`/`ALL`) and `ReelSearchMatcher.matchesTags(reel, selectedTags, mode)`. |
| `app/src/main/java/com/reel_library/app/data/cloud/VaultBackupExporter.kt` | Included `folders` in exported JSON metadata (`version = 2`). |
| `app/src/main/java/com/reel_library/app/engine/SummarizationEngine.kt` | Added `SummarizationPrompts.buildSystemPrompt(folders)` instructing AI to output `suggested_folder` and prefer general folder tags; added `summarize(caption, transcript, folders)` overload wired through Groq, OpenAI, and Claude engines. |
| `app/src/main/java/com/reel_library/app/worker/ReelIngestWorker.kt` | Seeds starter folders if DB empty, passes `availableFolders` to AI summarizer, resolves `folderId` via `FolderAutoRouter` (respecting `isFolderManual`), normalizes tags instead of blindly importing caption hashtags. |
| `app/src/main/java/com/reel_library/app/ui/screens/vault/VaultViewModel.kt` | Added folder seeding & local backfill (`seedFoldersAndBackfillReels`, `autoSortUnassignedReels`), folder CRUD & move methods, multi-tag search (`selectedTags`, `tagMatchMode`, `availableSearchTags`, improved `aiSearchSuggestions`), `folderReelCounts`, `activeProcessingIds`, persistent scroll/drawer state, updated `reprocessDemoReelsIfNeeded` / `reprocessReel` / `retryAudioTranscription` / `setContentOverride` for folder routing & tag normalization. |
| `app/src/main/java/com/reel_library/app/ui/screens/vault/VaultScreen.kt` | Added `LocalActiveProcessingIds`, `HomeFoldersRow`, multi-tag bar for both AI & non-AI search with `Match: ANY/ALL`, batch `Move` button in selection header, `FolderEditorDialog`, `MoveToFolderDialog`, scroll position save/restore, `BackHandler` fixes, `RecallStatusPill` (`Processing` badge + `Ready` replacing `Audio Not Available`), `Transcript Unavailable` labels, and folder pill + `Move to Folder` menu item in `ReelDetailScreen`. |
| `app/src/main/java/com/reel_library/app/ui/screens/vault/components/KnowledgeDrawer.kt` | Backed drawer state by `VaultViewModel`, removed `Audio Not Available` filter chip (folded into `Ready`), wired `activeProcessingIds` to drawer status dots, updated `AUDIO_UNAVAILABLE` dot color to `StatusReady`. |
| `app/src/main/java/com/reel_library/app/MainActivity.kt` | Passed `viewModel = vaultViewModel` to `KnowledgeDrawerContent`. |

---

## 3. Exact Next Steps on the New Device

1. **Sync / transfer the uncommitted changes** (commit to a WIP branch or push `release/v1.2.7` before switching devices).
2. **Verify build & unit tests**:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin --no-daemon
   ```
   Fix any compiler or test errors if reported (likely minor Compose import/signature tweaks if any).
3. **Optional small cleanup**:
   - In `KnowledgeDrawer.kt` (around lines 741–846), there are leftover `"Audio Not Available"` color-branch cases in `DrawerFilterChip` that are now unused dead branches (no longer rendered anywhere in the UI).
   - Check `BackHandler(enabled = isSearchActive && selectedReelIdForDetail == null)` in `VaultScreen.kt`: right now pressing Back collapses the search bar and *does* keep `searchQuery`/`selectedTags` cleared on `setSearchActive(false)` (only when the user explicitly collapses search, not when returning from Detail). Double-check on a device whether the user wants search bar to stay expanded with query after explicit Back vs only staying static when entering/exiting Reel Detail (the current code preserves it across Reel Detail and Drawer navigation).
   - Check `VaultScreen.kt` `BackHandler` on `selectedReelIdForDetail != null` inside `ReelDetailScreen` if any inner modal/dialog needs priority.
   - Check `LocalMediaPipeSummarizerEngine.summarize(...)`: it currently inherits the default overload delegating to `summarize(caption, transcript)`. If local Gemma/MediaPipe users also need folder suggestions in-prompt, override it to call `SummarizationPrompts.buildSystemPrompt(folders)`.
   - Verify Room migration `6 → 7` on a device/emulator that already has the **386 existing reels**! Ensure:
     - All 10 starter folders appear on Home with live reel counts.
     - Existing reels are automatically distributed into folders (no API calls).
     - `Content`-status reels land in `Content & Entertainment`.
     - Long-pressing a folder opens `FolderEditorDialog`.
     - Tapping the folder pill inside `ReelDetailScreen` opens `MoveToFolderDialog` and moves the reel cleanly (and keeps it there).
     - Multi-select `Move` button works in Selection Mode.
     - Selecting 2+ tags in AI search and non-AI search filters correctly and toggles `Match: ANY / ALL`.
     - Opening a reel while filtered/scrolled and navigating back preserves the exact search, tags, folder, loaded page count, and scroll position.
     - Reprocessing/ingesting shows a visible blue **`Processing`** badge with spinner in the top-right corner of cards.
     - No card or drawer filter chip displays `"Audio Not Available"` (shows **`Ready`** instead).
4. **Update backup import (if applicable)**
   - `VaultBackupExporter.kt` now writes `version = 2` with `folders`. Verify any future importer handles both v1 (no `folders`) and v2 exports gracefully (default `emptyList()` already handles this for deserialization).
5. **Test full debug APK install** and verify with the real vault:
   ```bash
   ./gradlew :app:assembleDebug --no-daemon
   ```

---

## 4. Quick Test Command Cheat Sheet

```bash
# Check working tree changes
git status --short

# Run all unit tests + compile check
./gradlew :app:testDebugUnitTest :app:compileDebugKotlin --no-daemon

# Build debug APK
./gradlew :app:assembleDebug --no-daemon

# Confirm no user-facing "Audio Not Available" UI labels remain
grep -rn "Audio Not Available" app/src/main/
```

---

## 5. Prompt to Resume on the New Device

Paste this into your next session to pick up immediately:

> Please read `FOLDER_AND_SEARCH_HANDOFF.md` and `AGENTS.md`. Resume verifying the uncommitted folder, multi-tag search, persistent Home/Drawer state, Processing badge, and Ready-label changes on branch `release/v1.2.7`. Start by running `./gradlew :app:testDebugUnitTest :app:compileDebugKotlin --no-daemon`, fix any issues, and clean up any leftover dead `"Audio Not Available"` color branches in `KnowledgeDrawer.kt`.
