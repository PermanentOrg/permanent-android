# Android · Stela V2 — verified contracts (folders children · record copy)

Verified against the merged iOS implementation (permanent-ios PR #573, commit `38d9622`;
updated 2026-07-30 against PRs #574/#575/#576/#580, and 2026-08-14 against iOS Development
`808aea6` + the stela source itself for VSP-1802), live production captures (2026-07-22),
and the published stela docs — in that order of authority. Written for VSP-1778 (Private
Files navigation), extended for VSP-1808 (Public Files), VSP-1810 (Public Gallery),
VSP-1806 (Search drill-in), VSP-1803 (Shared By Me drill-in), VSP-1802 (Shared With Me
drill-in), VSP-1788 (root resolution), VSP-1839 (Public Files root resolution), VSP-1842
(folder metadata reads), VSP-1840 (record detail / viewer reads) and VSP-1841 (record
rename / metadata edit writes); reuse for future Stela tickets instead of re-deriving.

## Root resolution — My Files (VSP-1788)

Replaces the V1 `folder/getroot` bootstrap: with the flag on, the private root is
discovered from Stela reads only. Verified against iOS Development (`ArchiveV2Endpoint`,
`MyFilesViewModel.resolveSectionRootTargetV2`, wire shape pinned in
`FilesViewModelTests.swift:2224`) and a live staging capture (2026-08-19).

- **The chain (2 reads, then the existing listing):**
  `GET api/v2/archives?callerMembershipRole=owner&…&callerMembershipRole=viewer&pageSize=100`
  (header `Request-Version: 2`, bearer auth) → match `items[].archiveNbr` string-to-string
  against the session's current archive (`PreferencesHelper.getCurrentArchiveNr()`) →
  `items[].rootFolderId` (numeric string, a **V2 folderId**, directly usable) →
  `GET api/v2/folders/{rootFolderId}/children` → the children are the **section roots**,
  short types `app-root` / `private-root` / `public-root` (live capture 2026-08-20 —
  the iOS spellings, NOT the `root.private` form previously assumed from the field-notes
  table); pick the private root (`type.folder.private-root` after mapper normalization,
  underscore spelling tolerated like iOS, display-name `"My Files"` as the safety net,
  folders only) → that child seeds the existing V2 navigation.
- **Query form:** repeated unbracketed `callerMembershipRole=` params (the form the
  server's own `nextPage` emits — NOT `[]`-bracketed, NOT comma-joined). All 6 roles are
  passed because the endpoint requires a query or a role. Both pinned by iOS unit tests.
- **Live archives payload (staging, 2026-08-20):** items carry, beyond the 7 fields
  Android decodes, `description`, `public`, `publicAt`, `allowPublicDownload`,
  `thumbnailUrls`, `owner`, `payerAccountId`, `milestoneSortOrder`, `createdAt`,
  `updatedAt`, `totalPages` — ignored by Moshi. Quirk: `pagination.nextPage` points at
  `/api/v2/archive` (singular) — irrelevant while pagination stays unused, but don't
  trust that URL if cursor paging is ever adopted.
- **`archive/change` does NOT carry a root id — live-verified 2026-08-19.** The ticket
  hypothesized it would; the raw staging response has `ChildFolderVOs`/`FolderSizeVOs`/
  `RecordVOs`/`ItemVOs` all `[]` and no root-folder scalar (fields beyond our Kotlin
  model: `milestoneSortOrder`, `vaultKey`, `allowPublicDownload`, `payerAccountId`,
  `view`, `viewProperty`, `imageRatio`, `publicDT`, `thumbDT`). The web-app likewise calls
  `/folder/getRoot` right after `/archive/change`. The archives search is the only source.
- **Refresh semantics: nothing is cached** (iOS parity). The 2-call discovery re-runs on
  every root load — My Files screen open and the archive-changed observer. Only the newest
  root load may commit (`rootLoadGeneration` in `MyFilesViewModel`), and a commit resets
  `folderPathStack` so a switch on a live ViewModel can't leak the previous archive's root
  into back navigation.
- **V1 failsafe unchanged:** any anomaly (archives fetch fails, no archiveNbr match — e.g.
  >100 memberships, missing/non-positive `rootFolderId`, children contract failure, no
  section-root child) falls back to V1 `getRoot`, whose record still carries `folderId` so
  drill-in stays on V2. Flag off runs the V1 path byte-for-byte. A discovery 401 can never
  logout (`treatStelaUnauthorizedAsSessionExpiry` stays off).
- **Hidden second job preserved:** V1 `getRoot` was the sole writer of the
  `PREFS_PUBLIC_RECORD_*` keys (publish-to-Public + profile banner). The V2 path finds the
  public section root (`public-root`, fallback name `"Public"`) among the same archive-root
  children and writes the same prefs through the same helper, which skips null fields — so
  a missing child leaves working prefs untouched on both paths. A superseded root load
  (rapid archive switch) is short-circuited in the repository before the prefs write, so a
  stale response can't stamp the outgoing archive's public root.
- **`getPublicRoot`:** own-archive Public Files now rides this same resolver (VSP-1839,
  next section); foreign archives can never use it (`/archives` is membership-scoped).

## Root resolution — Public Files, own archive (VSP-1839)

Rides the VSP-1788 resolver: the same archives→children chain now also hands the public
section root to navigation. **Android leads here** — iOS intentionally keeps
`folder/getPublicRoot` for public root discovery, so the mechanism proof is our own
shipped VSP-1788 code and its live captures, not an iOS PR; any backend quirk found on
this path is new information worth sharing with backend.

- **Chain and selection:** identical two reads (`GET api/v2/archives` → `rootFolderId` →
  `GET api/v2/folders/{rootFolderId}/children`); pick the public root
  (`type.folder.public-root` after mapper normalization, display-name `"Public"` as the
  safety net, folders only — the same live-verified constants the VSP-1788 prefs side
  effect already used). Implemented as `FileRepositoryImpl.getPublicRootV2`, a
  parameterization of the same private helper `getMyFilesRecordV2` delegates to
  (`getSectionRootRecordV2`).
- **Own archive only.** `/v2/archives` is membership-scoped, so foreign archives can
  never resolve through it: `PublicArchiveViewModel` (gallery/foreign browsing) and
  `PublicViewModel` (profile-banner thumb) stay on V1 `getPublicRoot` by design, and
  public folder deep links keep the V1 synthesized-record path (blocked on the
  `folder_linkId` resolver — see the link-migration doc).
- **No caching (decided at planning):** exact VSP-1788 parity — the 2-call discovery
  re-runs on every Public Files entry (2 reads vs V1's single call, accepted). The whole
  V2→V1 chain lives once in `MyFilesViewModel` (generation supersede guard, plus an
  in-flight flag that suppresses the onResume `refreshCurrentFolder` double-fetch);
  `PublicFilesViewModel` overrides only the two resolver legs
  (`resolveRootV2`/`resolveRootFailsafe`), its V1 body, and `commitRootRecord` — the
  latter solely to re-fire its root-ready replay event (pending deep-link navigation and
  uploads) after both a V2 success and a V1-failsafe success.
- **V1 failsafe unchanged:** any anomaly falls back to V1 `getPublicRoot` under the same
  generation guard; a discovery 401 can never log out. Flag off runs the previous V1 body
  byte-for-byte (push-only stack, no supersede guard — preserved deliberately). A missing
  `public-root` child among a resolvable root's children fails with a distinct
  DEBUG-only message (`section root … missing from the archive root's children`) — that
  would be backend data damage, not a transport error.
- **Prefs side effect shared:** both entry points keep writing `PREFS_PUBLIC_RECORD_*`
  from the same children, stale-guarded before the write; values are identical whichever
  screen resolves first. (V1 `getPublicRoot` writes nothing — the write is the bootstrap
  parity job, not new behavior.)

## Shared With Me → folder drill-in (VSP-1802)

- **Same endpoint, same bearer auth, one gate for both tabs.** Both tabs go through the
  same single call site (`SharedXMeViewModel.loadFilesOf`, same supersede machinery, same
  V1 failsafe) with the gate `useStelaMigration && folderId > 0` and **no session-archive
  condition** — foreign archives are the normal case on with-me, and the server resolves
  share membership per caller and item. This matches the merged iOS nav reads, which have
  no ownership condition either (iOS #576's session-archive gate applies only to the
  rename PATCH — a write). *(The by-me tab briefly kept VSP-1803's per-fetch
  `archiveNr == session archiveNr` re-check; removed 2026-08-14 — see the defect note in
  the VSP-1803 section.)*
- **The feasibility verdict that unblocked this ticket** (2026-08-14, verified in the
  stela source + tests, cross-checked against iOS Development): bearer-only V2 READS of
  share-membership foreign content **work**. The children route uses optional auth
  (`extractUserEmailFromAuthToken` — never throws), and the hydration SQL has an explicit
  share-membership leg (caller account → `access` table on the item's own
  `folder_linkid`); access rows **propagate to descendants** of shared folders. iOS
  shipped the same drill-in in PR #574 and never reverted it. The old "membership-foreign
  ✗" access-map entry was inferred from a PATCH — a write, and one never reproduced on
  Android; reads and writes authorize differently (reads filter, writes reject).
- **Per-item permissions come from the payload, not a stamp.** V2 children DO carry a
  top-level caller-resolved `accessRole` (share-membership-aware — stela computes
  least-permissive of caller-archive role and share role per pair, most permissive
  overall). The field is new: delivered by **PER-10716** (stela PR #835, merged
  2026-08-13 — the ★P1 mobile ask) and live on staging (capture 2026-08-14); the earlier
  gap-1 "missing" reports were accurate until then. On the wire the children route sends
  the **dotted** form (`access.role.viewer` — live capture), while the backend's own
  folders-page test expects short `"viewer"`; the mapper's dot-tolerance covers both and
  is therefore load-bearing. Platform difference to remember for cross-platform QA: iOS derives
  child roles by inheriting the entered folder's role (fail-closed to viewer); Android
  decodes the payload field in
  `ItemMapper.toRecordV2` (`AccessRole.fromStelaBackendValue`, short form, dotted-form
  tolerant), which fits our V1 parity goal (V1's
  `getLeanItems` returned true per-item roles). An absent role clamps to VIEWER in the
  mapper — V1 parity: a listed Record always carries a non-null role, and
  `isCreateAvailable`/the record menu rely on that. The by-me tab overrides with the
  session archive's role — retained VSP-1803 behavior, equivalent for own-archive
  content, not a payload gap.
- **The shares ROOT listing carries no `displayTime`** — the V1 `getShares` items hold only
  the legacy `displayDT`. Root rows therefore show no date while `edtf-date` is on, and
  "Adjust date and time" from the root item menu loads the record (`getFileData`) before
  it opens, so a complex EDTF date is blocked there too (verified on staging 2026-11-19).
- **The shares ROOT listing stays V1** (`POST share/getShares`) — at VSP-1802 time no V2
  aggregate route existed; `/folders/{id}/children` cannot serve it because the root
  spans many foreign archives with no single parent folder. *(Update 2026-08-17: the
  backend shipped the with-me half as PER-10715 — `GET /v2/archives/{id}/received-shares`,
  cursor-paginated, per-item caller `accessRole`, sharing-archive summary. Not adoptable
  yet: its `ItemSummary` carries no `folderLinkId`/`archiveNumber` — our
  `loadFilesOf` precondition and the retained V1 writes key on both — and there is no
  given-direction counterpart for by-me. Root migration = its own ticket once those land.)*
  *(Update 2026-09-28, Cecilia: the by-me folders half exists —
  `GET` archive shared folders, stela docs operation `get-archive-shared-folders`; the
  records half is **PER-10801**. The backend would rather **not** add `folderLinkId`/
  `archiveNbr` to received-shares. Android's answer (Slack reply sent 2026-09-28): they are only needed while the V1
  fallback and the V1 writes on shared items (leave share, copy/move) remain; once those
  have V2 versions, `folderId`/`recordId` are enough. The link resolver (PER-10942, was PER-10800) maps
  the other way and does not cover this.)*
  Back-to-root and root
  pull-to-refresh re-enter V1 by construction (`onRootSharesNeeded` →
  `SharesFragment.requestShares`). This is the last V1 dependency of the Shares
  navigation surface — V1-sunset bucket, alongside gaps 5–6.
- **Read failure mode is silent omission, never 401.** Children the caller isn't
  authorized for are dropped from a 200 listing; a fully inaccessible folder returns
  `items: []` (verified in stela tests) — indistinguishable from a genuinely empty or
  just-revoked share, and no V1 failsafe triggers. 401 on this read can only be
  token-level, and the 401-never-logs-out guarantee is unchanged (host-scoped
  `UnauthorizedInterceptor`, `treatStelaUnauthorizedAsSessionExpiry` OFF — see gap 7).

## Shared By Me → folder drill-in (VSP-1803)

- **Same endpoint, same bearer auth.** The single drill-in call site
  (`SharedXMeViewModel.loadFilesOf` — folder tap, deeper drill-in, back navigation, sort
  change, pull-to-refresh and the delayed post-upload/post-delete refreshes all funnel
  through it) branches to `getChildRecordsOfV2` behind
  `useStelaMigration && folderId > 0` (as shipped, VSP-1803 also required
  `isSharedByMe && archiveNr == session archiveNr` — see the defect note below for why
  both extra conditions are gone),
  with the V1 two-step (`navigateMin` + `getLeanItems`) as automatic failsafe. The
  **shares root listing stays V1** (`POST share/getShares` — no V2 route exists on either
  platform; iOS's proposed `GET /v2/shares?direction=…` was never built).
- **Shares-territory access map on V2** *(corrected 2026-08-14, VSP-1802 — the ✗ was
  inferred from a PATCH, a write; reads authorize differently)*: own-archive
  content ✓ bearer-only V2 · public foreign content ✓ bearer-only V2 · share-membership
  foreign content **✓ for READS** (stela's hydration SQL checks the caller's `access`
  rows, descendants included; see the VSP-1802 section) · foreign **writes**: a record
  PATCH with an Editor share answers **200** (staging, 2026-11-18, gap 7); the Android
  gate still keeps them V1/own-archive-gated, and other foreign writes are unchecked.
  Shared By Me is the first bucket
  **by construction**: `SharesViewModel.requestShares` splits by-me/with-me on
  `currentArchiveId == archive.archiveId` against the SESSION archive, so by-me items —
  and transitively their children — always belong to the session archive.
- **Defect found in QA (Sergiu, fixed 2026-08-14): the per-fetch
  `archiveNr == getCurrentArchiveNr()` re-check made the by-me V2 path dead at the root
  hop.** On by-me root rows `Record.archiveNr` comes from `itemVO.archiveNbr` in the
  `getShares` payload — which carries the **share counterpart's** archive, not the owning
  session archive (the ownership fact lives on the *wrapping* `ArchiveVO`, which is what
  the by-me split checks). So the re-check compared the counterpart's number to the
  session's and was **always false**: every root-level by-me drill-in silently ran V1.
  Levels below the first hop DID pass (their records come from V1 `getLeanItems`, whose
  `archiveNbr` is the owning archive) — which is why V2 logs still appeared in VSP-1803
  QA. Fix: the re-check is deleted; `isSharedByMe` already encodes session-archive
  ownership at listing time, and VSP-1802 established that reads need no ownership
  condition at all. Lesson recorded: **`itemVO.archiveNbr` in the `getShares` payload
  identifies the counterpart archive** — never use it as an ownership signal.
- ~~**Shared With Me is hard-locked to V1**~~ *(superseded by VSP-1802, 2026-08-14: the
  with-me drill-in now opens the gate without the ownership condition and decodes the
  payload `accessRole` — see its section above; the "blocked on gap 1" premise no longer
  holds, the field is on the wire)*. The `isSharedByMe` bundle discriminator
  (the with-me page always carries `SHARED_WITH_ME_ITEM_LIST_KEY`, the by-me page never
  does) now selects the gate variant and role source instead of locking with-me out.
- **401 semantics, verified structurally:** a V2 401 cannot log the user out.
  `UnauthorizedInterceptor` fires only on URLs containing `BASE_API_URL` (the V1 host);
  the Stela base is a different host, so a V2 401 surfaces as `onFailed` → V1 failsafe,
  never a session-expiry logout. A genuinely expired session then fails on the V1
  fallback call, which correctly triggers the normal logout.
- **Full supersede machinery — the first non-MyFiles screen to need it.** Unlike the
  gallery/search screens (`isBusy` guard, no refresh sources), Shared By Me has
  pull-to-refresh, a sort picker and two delayed background refreshes that can race a
  folder tap — so `SharedXMeViewModel` mirrors `MyFilesViewModel`'s supersede policy
  verbatim (newest generation commits or falls back; superseded failures never run the
  failsafe; forward-navigation taps retry once). Since VSP-1812 both ride the shared
  `FolderChildrenPager` generation guard instead of their own `childrenFetchGeneration`.
- **Shares-local derivations on the V2 path** (V1 parity): every mapped record gets
  `displayInShares = true` (share badges; what the V1 `getRecords` stamps) and, on the
  by-me tab, `accessRole =` the **session archive's role** from
  `CurrentArchivePermissionsManager` — retained as shipped behavior after VSP-1802
  showed the payload does carry a per-item role (own-archive items make both equivalent
  after the menu's inferior-clamp). The session role reproduces
  V1 because `RecordMenuViewModel` clamps with `getInferior(archive role)` and own-archive
  item roles are never below the archive role; stamping OWNER would overstate permissions
  for Editor/Curator members. Header title uses the tapped folder's own `displayName`
  (same as V1); the active sort is applied locally via `SortType.toComparator()`. No
  `parentFolderArchiveNr` stamp — its only consumer is the public-gallery copy-link
  button (`Workspace.PUBLIC_ARCHIVES`); Shares opens menus with `Workspace.SHARES`.
- **Pre-existing quirks found during VSP-1803 (all flag-independent, not fixed here):**
  the shares root listing only delivers **non-empty** lists (`SharesViewModel`), so a
  refresh returning zero by-me shares leaves the stale list on screen (the inverse of
  iOS #583's clear-early/fill-late race, which Android does not have); the ⋮ → Share
  sheet's pending-invites call (`ShareManagementViewModel.refreshPendingInvites`) already
  hits V2 **ungated**; root share rows show an empty size because V1 `ItemVO` carries no
  `size` field.

## Search → folder drill-in (VSP-1806)

- **Same endpoint, same bearer auth, same gate.** The single drill-in call site
  (`RecordSearchViewModel.loadChildRecordsOf` — folder tap, deeper drill-in and back
  navigation all funnel through it) branches to `getChildRecordsOfV2` behind
  `useStelaMigration && folderId > 0`, with the V1 two-step as automatic failsafe —
  the `PublicFolderViewModel` pattern verbatim. The **search query itself stays V1**
  (`POST search/folderAndRecord`, 10-result cap): no V2 search route exists on either
  platform.
- **The identity question — search results DO carry `folderId`.** The V1 search payload's
  `RecordVO` populates `folderId` on folder hits; proof is structural: the app classifies
  a result as a folder *only* when `folderId != null` (`Record.kt`), and only folders are
  drill-in tappable — a payload without it would render as a file and never navigate. So
  no `folder_linkId → folderId` resolver (gap 5) is needed here; the `folderId > 0` gate
  plus V1 failsafe covers any edge payload regardless.
- **iOS reference — search IS wired to V2, as a soft bridge** (`SearchFilesViewModel`
  opts into the flag; the tap seeds `v2NavigationTarget` with the tapped `FileModel` and
  still issues V1-shaped `NavigateMinParams`; `navigateMin` takes V2 only when
  `flag && target.folderId > 0`). iOS never asserts the payload carries `folderId` — it
  silently degrades to V1. Android expresses the same decision directly at the tap-site
  branch (the `Record` is already the parameter; no out-of-band target needed).
- **No supersede machinery** — a re-entrancy guard (`isBusy`, plus `isListing` since
  VSP-1812 so the skeleton can replace the spinner) allows at most one listing in flight (no
  pull-to-refresh, no sort picker), same rationale as the gallery. Next pages are dropped by
  `FolderChildrenPager` when a new listing starts.
- **Search-local derivations on the V2 path** (V1 parity): the header title uses the
  tapped folder's own `displayName` — which is what the *existing V1 search listener
  already uses* (it ignores the `getLeanItems` envelope name), so both paths are
  identical by construction; the V2 path lists in the folder's saved order, page by page
  (VSP-1812 — before it, a fixed `NAME_ASCENDING` was applied locally; V1 still sends that
  sort as a backend param). No
  `parentFolderArchiveNr` stamp — the V1 search path never sets it and nothing on this
  screen consumes it (no options/toolbar menu: `isForSearchScreen` suppresses it).
- **Section-agnostic by construction:** search has no section concept (no section in
  request, response, or nav args; results are scoped server-side to the session archive)
  and V1 addresses folders by `archiveNbr + folder_linkId` regardless of tree — the
  bearer-auth `/children` call is equally tree-agnostic (public trees verified in
  VSP-1810). The Shares surfaces have no search entry point, and the shared-tree gaps
  (1–2 below) can't bite because the search screen renders no permissions UI.
- **Operational note (iOS, 2026-08):** upstream iOS currently ships with
  `useStelaNavigation = false` in **every** build ("Ship with Stela V2 navigation
  disabled" — the 1.16.0 release deferred the epic; re-enablable at launch via
  `--forceStelaNavigation` on debug/staging builds). Android's gating is unchanged
  (staging flavor = on), but cross-platform QA comparisons must force the iOS flag on.

## Public Gallery (VSP-1810)

- **Same endpoint, same bearer auth.** The gallery's two children call sites
  (`PublicArchiveViewModel.loadFilesOf` — root listing of a public archive — and
  `PublicFolderViewModel.loadFilesOf` — sub-folder browsing) branch to
  `getChildRecordsOfV2` behind the same flag, mirroring `MyFilesViewModel`'s gate
  (`useStelaMigration && folderId > 0`), with the V1 two-step as automatic failsafe.
- **The iOS gallery reference is PR #576 (VSP-1811)**, merged 2026-07-29 — a dedicated
  gallery navigation PR (the migration artifacts still list foreign-public browsing as
  "pending"; they lag the merged code). Follow-up PR #582 moved gallery record *detail*
  to the V2 record endpoint — Android's `record/get` deep-link read stays V1 (candidate
  follow-up ticket).
- **Root discovery stays V1 `folder/getPublicRoot`** (V2 `/archives` lists only the
  caller's own memberships, so it cannot resolve a foreign archive — same on iOS). The
  V1 root response carries `folderId`, so the V2 fork engages from the root listing down.
- **Foreign archives on bearer: verified from Android** (staging QA session, 2026-08-05,
  OkHttp capture): `/children` serves another archive's public tree on plain bearer auth —
  matching iOS's 2026-07-28 verification (PR #576). The same session verified empty
  listings commit as verified-empty (42-byte `items: []`, no failsafe misfire), large
  (100KB+) listings, and zero V1 fallbacks across the full manual checklist.
- **No supersede machinery needed:** both gallery ViewModels keep their re-entrancy guard
  (`isBusy`, plus `isListing` since VSP-1812) — at most one listing in flight (no
  pull-to-refresh, no sort picker), so a listing either commits or falls back to V1. The
  public archive re-lists on every return to the screen; since VSP-1812 that re-list keeps
  the loaded rows (refresh page size) instead of showing the skeleton again.
- **Gallery-local derivations on the V2 path** (V1 parity): each mapped record gets
  `parentFolderArchiveNr` stamped from the listed folder (only consumer:
  `FileViewOptionsViewModel`'s copy-link button); the sub-folder ActionBar title uses the
  listed folder's own `displayName` (V2 has no parent-name envelope; same value V1 sent);
  the V2 path lists in the folder's saved order, page by page (VSP-1812; previously a fixed
  `NAME_ASCENDING` applied locally — V1 keeps it).
- **Deep-linked folders fall through to V1 by design:** the deep-link path synthesizes
  `Record(archiveNr, folderLinkId)` with no `folderId`, so the gate rejects it; its
  V1-listed children carry `folderId` and upgrade to V2 below that point (same graceful
  degradation as iOS's `navigateMin` folderId gate). The permanent fix needs the backend
  (gap 5 below — resolver ask raised 2026-08-06, comment on VSP-1810). Scope note: this
  is the ONLY deep-link family affected — private share links (`/share/{token}`) resolve
  by token and are already live on V2; record deep links have the analogous
  `file_archive_nr` vs `recordId` mismatch, but that belongs to the record-detail
  follow-up (iOS PR #582).
- **Copy-link caveats found during QA (both pre-existing, flag-independent):** the ⋮
  menu that reaches "Copy Link" on public folder screens is unreachable — a toolbar
  regression from the 2026-04 Share Preview redesign wipes per-screen menu state
  (**VSP-1833**, filed 2026-08-06); and `onCopyLinkBtnClick` builds the URL's first
  segment from the *logged-in* archive number, not the browsed one
  (`PublicArchiveViewModel.kt:107`, `FileViewOptionsViewModel` — unticketed). Neither
  affects V1/V2 parity; the V2 `parentFolderArchiveNr` stamp is what will gate the
  button correctly once VSP-1833 lands.
- Read-only surface: `Workspace.PUBLIC_ARCHIVES` menu branch hides all write actions
  regardless of record fields, so no permission derivation is needed. (Pre-existing,
  flag-independent gap: the file viewer derives its menu from the persisted workspace,
  which the gallery never sets — separate ticket; iOS pinned gallery permissions
  read-only in PR #576.)

## Public folders (VSP-1808)

- **Same endpoint, same bearer auth, no public variant.** The children call for the owner's
  Public Files tree is byte-identical to the private one — only root resolution differs.
  *(As shipped in VSP-1808, the root stayed V1 `folder/getPublicRoot`, whose response
  carries `folderId` so the V2 fork engaged from the root down; own-archive root discovery
  has since moved to the archives chain — My Files in VSP-1788, Public Files in VSP-1839,
  see the root-resolution sections above.)* iOS does the same drill-in (their PR #573
  already covered Public Files via ViewModel inheritance) and moved My Files root
  discovery to the archives chain in VSP-1787 (PR #574).
- **Foreign public archives** (another archive's public tree): iOS verified on staging
  (2026-07-28, their PR #576) that `/children` serves it on plain bearer auth — but root
  discovery must stay V1 `getPublicRoot`, because `/v2/archives` only lists the caller's
  own memberships. Android's `PublicArchiveViewModel`/`PublicFolderViewModel` were
  migrated in VSP-1810 (see the Public Gallery section above).
- Backend gaps 1–2 don't bite Public Files: item permissions are archive-derived there, and
  the pending-invitation badge is not rendered on that screen.

## Feature flag environment gating (fixed in VSP-1808)

`FeatureFlags.useStelaMigration = BuildConfig.STELA_MIGRATION_DEFAULT` — a per-flavor
boolean `buildConfigField` in `app/build.gradle` (`true` in staging; `false` in
production until release 1.18.0), so the flavor block owns the environment fact and the rollout flip is a
one-word gradle edit. Before the fix the flag was `BuildConfig.DEBUG`, which let a
productionDebug build send V2 calls to the production API — the exact leak iOS closed in
PR #575, refined in PR #580 after their QA's release-type staging build silently pinned
the flag OFF. Net rule on both platforms: flag on ⇔ environment is staging, in every
build type.
**Production flip (release 1.18.0, 2026-10-09):** production is now `true` too, matching
iOS Release-1.17.0, which removed its flag (V2 first, V1 failsafe, no remote switch). The
flag stays as a one-line rollback; removing it is a separate ticket.

## Request

```
GET {BASE_API_URL_STELA}api/v2/folders/{folderId}/children?pageSize=10[&cursor=<nextCursor>]
Headers: Request-Version: 2
         Authorization: Bearer <token>          (attached automatically by our OkHttp interceptor)
         X-Permanent-Share-Token: <token>       (share-preview flavor only — mutually exclusive use case)
```

- **Path**: both flavors use the **plural** `/folders/` form. The singular `/folder/` is a
  deprecated backend alias (byte-identical responses on production) and Android no longer
  calls it — the share-preview call moved to the plural route in VSP-1843, path only. The
  share-preview flavor still sends no `Request-Version: 2` header; the bearer flavor does.
- **`pageSize`** (required): `10` per page (`StelaAccountService.CHILDREN_PAGE_SIZE`, same as
  iOS) since VSP-1812, behind the migration flag. `99_999_999` (`MAX_CHILDREN_PAGE_SIZE`) still
  lists a whole folder in one call where that is needed — see Pagination below. Flag off: the
  share preview and every listing keep the single huge page.
- **`cursor`** (optional): the `folderLinkId` of the item *before* the first item you want.
  Android sends the previous response's `pagination.nextCursor` as is — never computed.
- **No sort parameter — by design.** Sort is a folder attribute; `/children` returns the
  folder's **saved** sort order. Since VSP-1812 the client lists in server order when the
  chosen sort equals the folder's saved sort, and sorts locally
  (`SortType.toComparator()`) only for a whole-folder listing — see Folder sort below.
- **401s must not force logout** — the V1 failsafe follows. On Android this is already true:
  `UnauthorizedInterceptor` only matches `BASE_API_URL`, not the Stela base. iOS sets
  `ignoreErrors = true` for the same reason. **This protection is on borrowed time**: it
  works only while V1 exists to detect real session expiry — see gap 7 for the V1-sunset
  plan and the `treatStelaUnauthorizedAsSessionExpiry` switch (added 2026-08-13, OFF).

## Response

```json
{
  "items": [ { ...folder or record... } ],
  "pagination": { "nextCursor": "...", "totalPages": 0, "nextPage": "..." }
}
```

### Contract-failure rules (drive the V1 failsafe)

- A 2xx body **without an `items` key is a contract failure, not an empty folder**. Only a
  present-but-empty `"items": []` means "verified empty".
- Every item must carry a positive numeric id for its kind (`folderId` for folders,
  `recordId` for records), a positive `folderLinkId`, and a non-empty `archiveNumber` —
  the retained V1 writes (delete/move/rename/share) key on `folder_linkId` + `archiveNbr`.
  One bad item fails the whole fetch → V1 failsafe.

### Items — field notes

Discrimination: **`isFolder = folderId != null && recordId == null`**. (An `itemType`
field ("folder"/"record") does appear on the wire — verified staging 2026-07-23 — but the
merged iOS code ignores it and discriminates by id presence; Android does the same.)

| Field | Notes |
|---|---|
| `recordId`, `folderId`, `archiveId`, `parentFolderId`, `parentFolderLinkId`, `folderLinkId` | **Numeric strings** (e.g. `"12345"`). Convert to Int at the mapper boundary only, with a `-1` sentinel for missing/non-numeric (`ItemMapper.toRecordV2`). The contract sheet's claim that `folderLinkId` is an integer is wrong — the wire sends strings. |
| `archiveNumber` | Non-numeric string (e.g. `"0001-test"`) — **never** int-convert. Also available nested as `archive.archiveNumber`. |
| `displayName` | Same as V1. |
| `displayDate` / `displayTimestamp` | Split by kind: **records → `displayDate`**, **folders → `displayTimestamp`** (ISO-8601). V2 sends them as `…T13:10:00.000Z` (live 2026-10-14); `toV1Timestamp()` normalizes them to `yyyy-MM-dd HH:mm:ss`. `fileCreatedAt`, `createdAt`, `updatedAt` also present. Both are the legacy `displaydt` column; the EDTF `displayTime` (both kinds) is shown first when set — see "Display date/time". |
| `type` | **Records keep dotted legacy forms** (`type.record.image`); **folders answer new short forms** (`private`; section roots are `private-root`/`public-root`/`app-root` — live-verified 2026-08-20, the earlier `root.private` example here was wrong). Android normalizes folders back to `type.folder.<short>` in the mapper so downstream consumers see V1-shaped values. Confirmed intentional server-side (`prettifyFolderType` in stela). |
| `status` | Same split: records dotted (`status.generic.ok`), folders short (`ok`, `copying`, `moving`). `copying`/`moving` → item non-tappable (`isProcessing`). There is **no `thumbStatus`** — a file with no thumbnails yet is treated as still processing (same derivation as the shares screen's `Record(ItemVO)`). |
| `parentFolder { id, folderLinkId }` | **Folders nest** parent info here; **records send it flat** (`parentFolderId`/`parentFolderLinkId`). Resolve flat-then-nested. Added in stela PR #773. |
| `paths { names, folderLinkIds, archiveNumbers }` | Full breadcrumb trail (stela PR #773). Android doesn't consume it (breadcrumbs are the client-side `folderPathStack`). |
| `size` | Bytes; present on folders too. |
| `accessRole` | **Top-level, caller-resolved, share-membership-aware** — stela computes least-permissive of caller-archive role and share role per pair, most permissive overall. New field: delivered by PER-10716 (2026-08-13). **Wire form on children is DOTTED** (`access.role.viewer`, live capture 2026-08-14) though the backend test uses short `"viewer"` — the mapper's dot-tolerance handles both. Decoded since VSP-1802 (`ItemMapper.toRecordV2` → `AccessRole.fromStelaBackendValue`, absent clamps to VIEWER). Platform difference for cross-platform QA: iOS derives child roles by inheritance instead of this field. |
| `shares[]` | `{ id, accessRole, status, archive { id, archiveNumber, name, thumbs } }`. **Populated for owner bearer requests** (verified live on staging 2026-07-23) — the earlier share-token capture's `null` was flavor-specific. Status filtering **differs by item kind** (2026-07-31): **record items** keep everything but deleted (`get_records.sql`), so `status.generic.pending` entries appear; **folder items** are filtered to `status.generic.ok` (`get_folders.sql`) — see gap 2. Feeds the shared/pending badge only — **item permissions stay archive-derived** (see gaps). |
| `pendingShares[]` | `{ id, email, name, accessRole }` — pending **email invitations** only (`invite_share` table), and only for owner/manager callers. Pending **shares to existing archives** (`share` rows with `status.generic.pending`) ride in `shares[]` on **record items** but are absent from **both** arrays on **folder items** — see gap 2. |

### Thumbnails — the rules that matter

- **Settled contract (backend confirmed 2026-07-27: no further changes planned; verified
  against a fresh JPG upload, record 89646, 2026-07-24):** records send the `.thumb.wNNN`
  renditions both flat (`thumbUrl200/500/1000/2000`) and nested under `thumbnailUrls`
  (`"200"…"2000"`, duplicates); **folders send only the nested object**. A fresh upload has
  no flat `thumbnail256` at first — the 256 access copy appears once processing finishes.
  Android reads the **nested** object only (covers records and folders alike; the flat
  `thumbUrl*` duplicates are not read on V2), with flat `thumbnail256` preferred when
  present.
- **Nested `thumbnailUrls."256"` is a LAST resort only, never for HEIC** *(refined 2026-07-30
  per iOS PR #575, replacing the earlier "never use" rule)*: it is the Archivematica
  access-copy thumbnail, blank for HEIC originals (white square). The `.thumb.wNNN` renditions
  always win — but a record created via the Stela V2 copies endpoint used to get **no**
  renditions — still true (live 2026-09-21, record 93188: all `.thumb.wNNN` slots empty), but a
  copy now does get its Archivematica **access copy** (~2 min after the copy), so the nested
  `"256"` last resort is exactly what gives it a thumbnail; see the copy section. Android
  (`ItemMapper.accessCopyThumb256`) uses it as the final fallback in the 200 slot, guarded by
  HEIC detection (`files[]` original format/type first, `uploadFileName`/`downloadName`
  suffix fallback). The 256/blur slot stays flat-`thumbnail256`-only, matching iOS
  `resolvedThumb256`.
- **Backend direction (Cecilia, 2026-09-28):** only the 256 thumbnail is filled going
  forward; the other sizes are not coming back for copies (and are not a requirement).
- A record with no `thumbnail256` and no nested 200 is treated as still processing
  (matches V1's spinner behavior for fresh uploads).
- Thumbnail URLs may arrive as **empty strings instead of null** — treat empty as absent.

### Pagination — pages of 10 (VSP-1812, behind the flag; iOS PR #595)

- **Rules:** page 1 = 10 items; each next page = 10 with `cursor = nextCursor`.
  The list **ends when `nextCursor` is null, or when the page slots asked for reach
  `totalPages × pageSize`** (`FolderChildrenPager.isLastPage`, VSP-1868). Without `totalPages`
  a page shorter than `pageSize` ends it (the old rule, still iOS's `isLastChildrenPage`).
  Why: `nextCursor` stays set on the last page, and the server can return a **short page
  before the end** — staging folder 44881 (2026-10-19): page 1 had 9 items for `pageSize=10`
  with `totalPages: 2`; page 2 held 5 more. A refresh (pull, return to the screen, post-upload/delete
  reload) asks for `(loaded / 10 + 1) · 10` from page 1, so the user keeps what they scrolled.
- **Whole-folder listing (`pageSize = 99_999_999`)** when: the chosen sort is not the folder's
  saved sort (viewer, failed save, unknown saved sort) — then sorted locally; Select all on a
  partly loaded folder; a next page that repeats only rows already listed (relist); the
  section-root lookup (a root could sit past page 1). The V1 failsafe is always whole-folder.
- **Late replies:** `FolderChildrenPager` lets only the newest listing commit, and drops a next
  page as soon as another listing starts (sort change, refresh, navigation).
- Rows repeated across pages are dropped by `folderLinkId` (kept as a guard; the 2026-10-16
  tiebreaker should stop repeats).
- **`totalPages`** = page count of the whole folder at the requested `pageSize` (staging
  2026-10-19: folder 45495 → 17 at 10, 6 at 30; single-page folders → 1; empty → 0 with no
  cursor). It was `0` with 9 items until the stela pagination fixes (Cecilia, Slack
  2026-10-16), which also added a sort tiebreaker so equal names keep one order across pages
  and calls. There is still **no item
  count**: the "N Folders, M Files" end footer is **counted from the loaded rows** and shown
  only when the list is complete (iOS does the same).
- **Share-link preview** requests one page of 10 (it shows ≤ 4 tiles).
- Backend ticket **PER-10803** (2026-09-25, epic PER-10752) still covers a reliable
  `nextCursor` (null on the last page) and full pages; the end rule above works around both.
- An undocumented `pagination.nextPage` convenience URL exists (itself on the plural path).

## Folder sort — save + server order (VSP-1812, behind the flag; iOS PR #592)

- **Save (iOS parity):** `PATCH api/v2/folders/{folderId}` with `{"sort": "<value>"}` and
  `Request-Version: 2`; counted as saved **only if the reply echoes `data.sort`**. A **400**
  sets a process-wide flag (`FileRepositoryImpl.stelaRejectsSortPatch`) and every later save
  goes straight to V1 `POST folder/sort` (`FolderVO { folder_linkId, sort }`, success = echoed
  sort null or equal) until the app restarts; any other PATCH failure uses V1 for that save.
  PATCH only for own-archive folders (`isEligibleForStelaPatch`); a PATCH 401 cannot log out
  (V1-host-scoped interceptor) — iOS's PATCH 401 does.
- **Status (published stela docs, read 2026-10-05):** the folder PATCH body lists only
  `displayDate`, `displayEndDate`, `displayTime`, `location` — **no `sort`**. Expect
  PATCH → 400 → V1 until the backend adds it; the client switches by itself (re-verify live).
- **Values:** Stela `alphabetical-ascending|-descending`, `date-ascending|-descending`,
  `type-ascending|-descending` ↔ V1 `sort.alphabetical_asc`… (`SortType.fromServerValue`
  accepts both).
- **Who saves:** My/Public Files — archive role with edit rights; Shared — the folder's own
  role with edit rights. Everyone else changes the order on the device only (whole folder).
- **Saved sort sources:** V2 `ItemDTO.sort` (folder items), V1 `FolderVO.sort`, V1 share rows
  `ItemVO.sort` (iOS reads it too). V1 `getLeanItems` children carry none → whole-folder
  listing below such a folder. Entering a folder adopts its saved sort.

## Folder metadata — GET /v2/folders (VSP-1842, source-verified 2026-09-17)

Batch folder read by **`folderId`**. Verified against the stela `main` source
(`folder/controller/controller.ts`, `validators.ts`, `service.ts`, `queries/get_folders.sql`,
`controller/get_folders_page.test.ts`), the published docs and iOS Development
(`FolderV2Endpoint.getFolderById`). **Live staging capture 2026-09-21:** the share sheet's
`GET /v2/folders?folderIds[]=44876&pageSize=1` (Vacation folder) answered 200 with one item
carrying `shares[]` incl. the pending `2010` — no V1 failsafe fired; the singular alias
returned the same item without `pagination`.

**Two routes, one handler family — NOT byte-identical (unlike the children alias):**

| | Plural `GET api/v2/folders` (documented, use this) | Singular `GET api/v2/folder` (deprecated alias) |
|---|---|---|
| `folderIds[]` | required, repeated (`folderIds[]=1&folderIds[]=2`; Retrofit's `%5B%5D` encoding is accepted) | required |
| `pageSize` | **required**, integer ≥ 1 — missing → **400** (pinned in `get_folders_page.test.ts`) | not accepted |
| `cursor` | optional; a `folderId`; results page in **ascending `folderId`** order | — |
| Response | `{ items: folder[], pagination: { nextCursor, nextPage, totalPages } }`; `nextCursor` = last item's `folderId`, **non-null even on the last page**; a cursor past the end returns `items: []` | `{ items: folder[] }` |
| Auth | bearer or `X-Permanent-Share-Token`, both optional (`extractUserEmailFromAuthToken`) | same |

- **Android convention:** `StelaAccountService.getFolders(folderIds, pageSize)` via
  `NetworkClient.getFoldersV2(folderIds)` sends **`pageSize = folderIds.size`** — one page covers
  every requested id, so no cursor loop. Neither iOS (`getFolderById`: plural, single id, *no*
  `pageSize`) nor the pending-invite read (singular alias, no `pageSize`) had a convention to copy.
  Against current stela the iOS plural call should answer 400 (they fall back to V1) — a
  QA-relevant platform difference, not an Android concern.
- **Pending-invite read stays on the singular alias** (`StelaAccountService.getFolder`, ungated
  V2, `FolderResponse`/`FolderItemDTO`) — deliberately untouched by VSP-1842. Moving it to the
  plural route = adding `pageSize=1`; opportunistic.
- **Items reuse the children item shape** (`ItemDTO` → `ItemMapper.toRecordV2`, response
  `FoldersResponse`). Wire fields *(source)*: `folderId` **and** `id` (same value), `folderLinkId`,
  `archiveNumber`, `size`, `displayName`, `displayTimestamp`, `displayEndTimestamp`, `displayTime`,
  short `type`/`status`/`sort`/`view`, `parentFolder{id,folderLinkId}`, `archive{id,name}`, `paths`,
  `thumbnailUrls{"200","256","500","1000","2000"}`, `location`, `tags`, `imageRatio`, `publicAt`,
  `createdAt`, `updatedAt`, `accessRole`, `shares[]`, `pendingShares[]`.
- **`accessRole` AND `shares[]` are both present** — the folder schema lists `accessRole` as
  required and `mapFolderRow` emits it (caller-resolved, **short form** via `resolveAccessRole`)
  next to `shares[]`. The old epic note "accessRole removed in favor of shares" is wrong for
  this route too.
- **`shares[]` on this route** *(source)*: `{ id, accessRole, status, archive{ id, thumbUrl200,
  name } }` — `accessRole`/`status` are **raw DB dotted** passthrough (`access.role.viewer`,
  `status.generic.pending`), and the share archive has **no `archiveNumber`** (children shares
  do carry it). Status filtering: since stela `39ef0144` (2026-08-31, **v0.95.0**, prod
  2026-09-02) `get_folders.sql` keeps every non-deleted share and `mapFolderRow` returns them
  all to callers **≥ Manager**; lower roles get `status.generic.ok` only. That is gap 2's fix
  (**PER-10738, stela PR #849**, announced by Cecilia 2026-09-16) — and it covers the **children**
  route too, whose folder items are hydrated by the same `getFolders` query and `mapFolderRow`.
- **`pendingShares[]`** — email invites, `null` unless the caller is owner/manager of the
  folder's archive.
- **Share-sheet mapping rule (Android):** `toRecordV2(includePendingInvitesAsShares = false)` —
  the sheet lists invites from its own pending-invite read, and an invite has no `shareId` /
  archive to approve; merging it would render a bogus pending row with live Approve/Deny.
  List rows keep the default (invites counted in the badge, VSP-1778 behavior).
- **Self-archive shares are dropped client-side** *(live 2026-09-18, record 73967 + folder 45497 on
  staging)*: V2 `shares[]` includes a share whose `archive.id` equals the item's own `archiveId`
  (likely created by requesting access on one's own approval-restricted link); V1 `record/get`
  returned `ShareVOs: []` for the same record. Web (V2) shows it as "shared with The Flavia
  Archive". `ItemMapper.buildShares` skips such entries so the listing badge and the share sheet
  match V1. Deliberately not raised with backend (minor); the client filter is the resolution.
- **Contract-failure rules (→ V1 `folder/get` failsafe):** non-2xx; 2xx without `items`;
  requested `folderId` absent from `items` (the caller can't see it — `items: []` is not "no
  folder"); a share with non-positive `id`/`archive.id` or an `accessRole` outside the six
  dotted values (Android's `Share()` would clamp it to VIEWER and a later role edit would
  *write* that downgrade); folder with non-positive `folderId`/`folderLinkId` or empty
  `archiveNumber`. The mapped record's `shares` is coerced to a non-null list (V1 parity: the
  sheet mutates it in place). The repository also requires the returned `folderLinkId` to
  equal the tapped record's (`getFolderV2(folderId, folderLinkId, …)`) — every share write keys
  on it — and reuses the children read's write-critical-id predicate.
- **Call-site inventory (VSP-1842, complete):** the only remaining V1 `folder/get` callers were
  `ShareManagementViewModel.refreshShares` (folder branch — **migrated**, gate
  `useStelaMigration && folderId > 0`, silent V1 failsafe, 401 cannot log out) and
  `PermanentFCMService.requestFolderBy` (push fallback holding only the payload's
  `folder_linkId` — **stays V1**, identity gap; joins the resolver-blocked bucket below, backend
  ask: `folderId`/`recordId` in the FCM payload or the gap-5 resolver).

## Record detail — GET /v2/records/{id} (VSP-1840, source-verified 2026-09-21)

Replaces V1 `POST record/get` for every read that feeds the fullscreen viewer, the metadata
tabs and edit prefill, Send a copy, Download, the tags-screen refresh and the share sheet's
record refresh. Verified against the stela `main` source (`record/controller/controller.ts`,
`record/service.ts`, `queries/get_records.sql`, `middleware/authentication.ts`,
`access/permission.ts`, the `file_url_refresh`/`thumbnail_refresh` packages and the
controller tests), iOS Development `4d0b3a63` (`RecordV2Endpoint`, `RecordV2Models`,
`FilePreviewViewModel`, fixtures in `FilesViewModelTests.swift:685` and
`FilePreviewViewModelTests.swift:23`) and the published docs. **Live staging capture
2026-09-21 (five image records opened in the viewer, incl. a fresh V2 copy; zero V1
`record/get` in the log):** `displayDate`/`createdAt`/`updatedAt` arrive as
`2023-02-28T16:51:00.000Z` (the normaliser is needed), `files[].createdAt` as `…+00:00`;
`files[]` items carry exactly `fileId, size, type, format, fileUrl, downloadUrl, createdAt,
updatedAt` — no `contentType`/`width`/`height`; flat `thumbnail256` is an **empty string**;
flat `thumbUrl200` and nested `"200"` are identical; `accessRole` is short (`owner`) — the
backend announced the caller-resolved `accessRole` on records the same day (2026-09-21), and
Android reads it into `FileData.accessRole` for the metadata edit permission;
`tags[].id` arrived as a **string** (`"1037"`, iOS's fixture has a number — both decode);
`location` is the full object with every field `null` when unset; `shares[]` on a record
included a self-archive share (id 1881) — the mapper's self-share filter applies.
**Second capture 2026-09-22 (22 viewer reads, own archive, zero V1 `record/get`, zero
non-2xx):** HEIC original (89656) and a **copied HEIC** (93189) both carry an
`archivematica.access` / `type.file.image.jpg` row → the ladder picks the access-copy JPEG,
as on V1; the copied HEIC's listing item has every `.thumb.wNNN` slot empty and only the
nested `"256"` set, which the HEIC guard skips → its row has no thumbnail (VSP-1790 copy gap,
now HEIC-only). PDF (77512): record `status` is **`status.generic.error`** yet `files[]` is
complete (original `type.file.pdf.pdf` + an access copy typed `type.file.unknown.null` →
`application/octet-stream`, ignored by the ladder) → `pdfPreviewURL` = the original, renders.
ODS (89848): original `type.file.spreadsheet.ods` → octet-stream, access copy
`type.file.pdf.pdf` → the PDF preview route, as VSP-1822 designed. Swiping issued one read
per newly reached page. **Third capture 2026-09-22 (18:17, zero non-2xx):** **foreign public
detail — the acceptance case — reads V2**: three records of archive `00s7` (archiveId 1997,
`publicAt` set, `accessRole: viewer`) opened from that archive's gallery answered `200
{ data }` on plain bearer, no `record/get`; their `files[]` carry the original HEIC plus a
**`file.format.converted`** JPEG (older records; no `archivematica.access` row), so the
ladder's access-copy branch does not match and the original is loaded — the same pick V1
makes for the same rows. **Shared With Me stays V1 by the gate**: two records of archive 2137
went straight to `POST record/get` with no V2 attempt. **Shared By Me** (own archive) read
V2. **Record share sheet** (⋮ → Share) on three records: the sheet's refresh and the
pending-invite read both hit `GET /v2/records/{id}` (two reads per open), then V1
`share/getLink` + V2 `share-links` for the link (the known link-id dependency). Still
unverified live: video, audio, Download, Send a copy, bulk edit prefill, the public record
link, the offline card, and the miss/unauthorized `200 {}`.

**Routes (one handler family, mounted at `/api/v2`):**

| | `GET api/v2/records/{recordId}` (use this) | `GET api/v2/records?recordIds[]=&pageSize=` (batch) | `GET api/v2/record…` (deprecated aliases) |
|---|---|---|---|
| Params | none | `recordIds[]` and/or `archiveId`; **`pageSize` required** (400 without, like `/folders`); `cursor` = last item's `id`, ascending `recordid` | batch alias takes no `pageSize`, answers a bare array |
| Response | `200 { data: record }`; **a miss or an unauthorized read answers `200 {}`** — no `data` key *(source; no upstream test)* | `{ items[], pagination }`; unauthorized items silently omitted | — |
| Auth | optional bearer **or** `X-Permanent-Share-Token` (`extractUserEmailFromAuthToken`) | same | same |

Android uses the single route only, one call per viewer page (`FilesContainerFragment`'s
`offscreenPageLimit = 2` → up to five reads on open, same cardinality as V1 and as iOS, which
preloads its neighbours page by page). The batch route exists on the server but neither
platform adopted it — an optional later optimisation.

- **Authorization (`get_records.sql`):** a row is returned when the caller is an OK member of
  the record's archive, OR holds an OK `access` row on the record's folder_link (share
  membership), OR the record is public (`publicdt <= now()`), OR the share token matches an
  unrestricted link on the record or an ancestor. Pending members get nothing. So bearer-only
  reads serve **own-archive**, **foreign public** (the AC case; pinned by
  `get_record_legacy.test.ts`) and share-membership foreign records alike.
- **Android access gate (client-side, `FileRepositoryImpl.isEligibleForStelaDetail`):**
  own-archive records (`archiveId == session archive`) plus foreign records the caller vouches
  are public — `FileSessionData.allowsForeignStelaDetail` is true when the viewer was opened
  from the gallery (`FileSessionData.workspace == PUBLIC_ARCHIVES`, set by each opener) (iOS: `allowsForeignStelaDetail` when the presenter is
  `PublicArchiveViewModel`). **Shared With Me detail stays V1 by this gate** (decision
  2026-09-21, iOS parity) although the server would authorize it — opening it is a follow-up
  needing one live check. A missing `archiveId` fails closed to V1.
- **A dead bearer is anonymous, not 401.** The record routes never 401 on auth (only strict
  routes like `/v2/archives` do); with a FusionAuth-inactive token a private record answers
  `200 {}`, which the client treats as a contract failure → V1 failsafe (plus the gap-8
  `isBearerRejected` guard once a root load has tripped it). A genuine Stela 401 still cannot
  log out (V1-host-scoped interceptor).
- **Contract-failure rules (→ V1 `record/get`):** non-2xx; 2xx without `data`;
  `data.recordId` ≠ the requested id; `folderLinkId` ≠ the tapped record's; empty
  `archiveNumber`; **no file carrying a `fileUrl` or `downloadUrl`** (iOS's thin-payload guard
  — a file-less processing record then fails on V1 exactly as before). The share-sheet read
  adds `hasCorruptShare()` and the children read's write-critical-id predicate.
- **Wire shape** *(source; ids numeric strings, enums dotted, top-level `accessRole` short)*:
  `id` + `recordId` (duplicate), `displayName`, `archiveId`, `archiveNumber`, `description`,
  `publicAt`, `downloadName`, `uploadFileName`, `size` (number), `displayDate`, `displayTime`
  (EDTF), `fileCreatedAt`, `imageRatio`, `thumbUrl200/500/1000/2000`, `thumbnail256`,
  `thumbnailUrls{200,256,500,1000,2000}`, `status`, `type`, `createdAt`, `updatedAt`, `altText`,
  `files[]`, `folderLinkId`, `folderLinkType`, `parentFolderId`, `parentFolderLinkId`,
  `parentFolderArchiveNumber`, `tags[]{id (number), name, type}`, `shares[]|null` (dotted
  `accessRole`/`status`, archive `{id, thumbUrl200, name}`, pending entries only for callers
  ≥ Manager since v0.95.0), `pendingShares[]|null` (owner/manager only),
  `location{streetNumber, streetName, locality, county, state, country, countryCode,
  displayName, latitude, longitude, …}`, `archive{id, archiveNumber, name}`, `accessRole`.
  Decoded into the children `ItemDTO` (`RecordResponse.data: ItemDTO`) — the record is the
  children record-item shape plus detail fields.
- **`files[]` item:** `fileId`, `size`, `format` (`file.format.original` |
  `file.format.converted` | `file.format.archivematica.access`), `type` (`type.file.image.heic`,
  `type.file.video.mp4`, `type.file.pdf.pdf`, …), `fileUrl`, `downloadUrl`, `createdAt`,
  `updatedAt`. **Absent vs V1 `FileVO`: `contentType`, `width`, `height`, `urlDT`.** Record-level
  absent vs V1: `derivedDT`, `thumbStatus`.
- **Mapping rule (Android):** `ItemMapper.toRecordVO()` builds a V1-shaped `RecordVO` so the
  unchanged `FileData(recordVO)` keeps its variant ladder and PDF routing (iOS does the same
  through `toRecordVOPayload`). `contentType` is **derived from `files[].type`** with iOS's
  table: `image/<sub>` (`jpg` → `jpeg`), `video/<sub>`, `audio/<sub>`, `pdf` →
  `application/pdf`; any other class goes through Android's `MimeTypeMap` by subtype (DOCX,
  XLS, ODS → their real MIME, so Share to another app keeps the type), falling back to
  `application/octet-stream`; non-`type.file.*` → null. iOS stops at octet-stream for these.
  Timestamps are normalised to V1's `yyyy-MM-dd HH:mm:ss` (V2 sends `…T00:00:00.000Z` on the
  record and `…+00:00` on files). `location.state` → `LocnVO.adminOneName`; V2 always sends a `location` object
  (fields `null` or `""` when unset) where V1 sends `null`, so blank fields map to `null` and an
  object with no address and no coordinates maps to no `LocnVO` — the Info tab hides the
  Location row and map only on `null`; `tags[].id` (a
  JSON number) → `TagVO.tagId`. `fileCreatedAt` → `derivedCreatedDT` ("File created" row);
  **`derivedDT` ("Created" row) and `width`/`height` have no V2 source** (live-verified
  2026-09-21 and by QA 2026-09-23). Backend guidance (Cecilia, 2026-09-25): use another date
  and hide the dimensions — web doesn't show them. So `derivedDT` is filled from `displayDate`
  (it starts as the derived date; a user-edited date shows here too), and the Details tab hides
  the Width/Height rows when the value is unknown — on V2 always, on V1 for files without
  dimensions (PDF, documents), which showed `-` before; V1 images and videos still show them. iOS leaves
  "Created" blank and shows `-` for the dimensions.
  Thumbnails follow the settled rule: flat `thumbnail256` only for the 256 slot, nested
  200/2000 first, HEIC-guarded nested `256` as the last resort in the 200 slot.
- **Per media type (same `file` rows V1 served):** image → the ladder prefers the
  `image/*` **access copy** (decodable JPEG; the HEIC workaround — Android keeps this, iOS
  loads the original and decodes HEIC natively); video → any `video/mp4` variant first
  (converted rendition when present), else any `video/*` — **Android keeps its V1 ladder**
  (decision 2026-09-21); iOS plays the original and falls back to `file.format.converted`
  only when AVPlayer fails, an AVPlayer-specific fix — a QA-relevant platform difference;
  audio → no player on Android, WebView `loadUrl` as before; PDF → original `fileUrl` in the
  native PDF view; spreadsheets/documents → the `type.file.pdf.pdf` +
  `file.format.archivematica.access` rendition's `fileUrl` (download stays on the original);
  just-copied record → a fresh V2 copy has no `.thumb.wNNN` renditions but gets its access
  copy about 2 min after the copy (live 2026-09-21, record 93188: `files[]` = original +
  `archivematica.access`, nested `"256"` set, everything else empty): the row shows the
  access-copy thumbnail and is tappable, the viewer seeds the blur from it and loads the
  access-copy JPEG; a copied document shows the failure card until its access copy exists and
  Retry refetches (iOS removed its bounded poll for the same reason).
- **URL signing / expiry — identical to V1.** `fileUrl`/`downloadUrl`/`thumbUrl*` are read
  straight from the `file.fileurl`/`file.downloadurl`/`record.thumburl*` columns; they are
  CloudFront-signed (`Expires`/`Signature`/`Key-Pair-Id`) by weekly cron jobs with a
  **1-year** validity, re-signed when < 1 month remains. V2 exposes no `urlDT`. Neither client
  handles expiry; the viewer refetches the record on Retry / connectivity restored, as before.
  QA: one record's V1 and V2 `fileURL` strings should be identical. (V1 PHP not inspected —
  "same columns" is inferred from stela reading them directly.)
- **Stays V1 (identity gaps, both listed in the link-migration doc):** the public record
  deep-link lookup (`PublicArchiveViewModel.getRecord(fileArchiveNr)` — holds only
  `file_archive_nr`; the viewer read that follows rides V2 because the V1 answer supplies
  `recordId`/`archiveId`, the same shape iOS has) and the FCM push record lookup
  (`PermanentFCMService.requestRecordBy` — `folder_linkId` only).
- **Flag-off nuance:** the migrated call sites now share one listener; a V1 response with a
  2xx status but no record body (malformed) surfaces as `onFailed` where Send a copy used to
  fire a null share event and bulk edit prefill used to count a null `fileData`. Normal V1
  traffic is byte-identical.

## Record copy — POST /v2/records/{id}/copies (VSP-1790, verified 2026-08-24)

The first V2 **write** on the file surface. Verified against iOS `Development` (#575's copy
work, intact through the #587 merge — later PRs only changed the flag default and V1 HEIC
guards) and the stela `main` source (`packages/api/src/record/service.ts`); the published
stela docs page omits the request/response schema entirely.

**Request** — `POST api/v2/records/{recordId}/copies`, headers `Content-Type:
application/json` + `Request-Version: 2` + bearer, no share token. Body is exactly one key:

```json
{ "destinationFolderId": "42" }
```

The destination **folderId** (not `folder_linkId`, not `archiveNbr`) as a numeric string —
iOS pins the one-key body in a unit test. One request per record, **serial**; there is no
batch form and no folder-copy route (folders stay V1). Android: `StelaAccountService.copyRecord`
via `NetworkClient.copyRecordV2`, body model `CopyRecordV2Request`.

**Response** — `200` with `{ "data": <full V2 record> }`, but neither platform decodes it:
success is the 2xx alone, and the pasted item surfaces through the normal destination-folder
refetch. Errors use the standard V2 envelope: `400` (incl. "Not enough storage to make a
copy"), `403`, `404`, `500`.

**Why V2**: the copy runs in **one DB transaction** server-side (storage check + copy), so a
failed copy leaves nothing behind — the fix for V1's orphaned invisible files (PER-10599).

**Source eligibility (client gate, both platforms)** — records only, `recordId > 0`, and the
record's archive must be the **session archive**. The server requires Owner on the *origin*
archive for cross-archive copies, so shared-with-me / shared-by-me / public-gallery foreign
sources 403 on V2 and stay V1 (the #582 foreign relaxation covered reads only). Android gates
in `FileRepositoryImpl.isEligibleForStelaCopy` against `prefsHelper.getCurrentArchiveId()` —
deliberately *not* iOS's `currentArchive` predicate, which reads the *viewed* archive and is
a known latent bug (#576 fixed the same class for rename via `isInSessionArchive`; copy was
never migrated). Destination side, the server wants Curator+ — **Manager+ when the
destination is the public or app workspace** (affects publish; QA with a Curator).

**Failure semantics — no failsafe, ever.** This write inverts the navigation tickets' V1
failsafe rule: an ambiguous V2 failure (timeout after the server committed) retried on V1
would duplicate the copy. Both platforms: no V1 fallback, no retry, all failures collapse to
the generic error, refresh shows server truth. Multi-select is best-effort serial (a failed
item doesn't abort the rest); the aggregate reports success only if every item succeeded.
The POST carries **no idempotency key**, so a blind client retry after a timeout can
duplicate — open backend question. Mixed selections split: eligible records → V2 serial,
folders + foreign items → one V1 batch after them. PUBLISH rides the same routing (it is a
copy into the public workspace; destination folderId from `getPublicRecordFolderId()`,
0/missing → pure V1). MOVE never touches V2.

**Fresh-copy thumbnails — PARTLY fixed server-side (live 2026-09-21, record 93188, copied
16:06, captured 19:12): the copy now gets its Archivematica access copy (`files[]` row +
nested `thumbnailUrls."256"`, created 16:08) — so Android's HEIC-guarded access-copy fallback
shows a thumbnail and the row is tappable; the `.thumb.wNNN` renditions and flat
`thumbnail256` are still all empty for copies. The VSP-1790 QA blocker is cleared for
Android; the deferred client mitigation below is no longer needed; the stela change was not
identified.** **Closed 2026-09-28 (Cecilia, Slack):** the backend fills only the 256 thumbnail
going forward, so copies will never get the `.thumb.wNNN` renditions — not a bug, no ask left.
Android already prefers the 256 thumbnail (VSP-1724). Unverified edge: a **HEIC** copy has no
usable 256 fallback (see the thumbnail rules), so it may stay a spinner — check on staging
before raising it. **History:** as found
2026-08-24 (staging, records 90925/90926), a V2-copied record got **no thumbnail at all** —
not "no renditions until processing finishes". The copy POST's own 200 response and every
later children refetch (+1 min, +4 min) return `status.generic.ok` with all five
`thumbnailUrls` slots, all flat `thumbUrl*` fields and `thumbnail256` **empty**, and
`files[]` holding only the copied original. The web app shows no thumbnail for the copy
either — this is server-side, source-verified in stela `main`: `copy_record.sql`'s record
INSERT **omits every `thumburl*`/`thumbnail256` column**, its file INSERT copies only the
`file.format.original` row (no access copy), the `file` `copy` event row is audit-only,
and the `access_copy_attacher` is an S3-upload-triggered Lambda that never fires for
copies. Nothing regenerates the missing thumbnails. Consequences: Android's
"file without thumbnail = still processing" rule leaves the pasted copy a **permanent
spinner and non-tappable** (worse than web's blank slot) — QA-blocking for VSP-1790;
backend ask raised (copy the thumb columns from the source record — same bytes, same
renditions — or enqueue regeneration for copies). Re-verified 2026-08-25: record 90925
still had zero thumbnails 26+ hours after creation. **Client mitigation designed,
deferred (2026-08-26)**: the copy's original file *is* viewable (`FileData` falls back
to the original when no access copy exists; the progressive viewer's S5 state handles
the missing thumbnail), so tap can be re-enabled by splitting `isProcessing` — spinner
stays, a new `Record.isTapBlocked` (true on V2 only for `copying`/`moving` status,
mirrors `isProcessing` on V1) feeds the three `onRecordClick` guards. Trade-off: also
un-blocks mid-processing fresh uploads on flag-on listings. Android otherwise keeps its V1 paste
surfacing (optimistic insert + one 3 s refresh, no iOS-style polling — decision
2026-08-24).

**Folder copy / folder publish — V1 `folder/copy` drops access copies (VSP-1868, live
2026-10-08).** A folder is never V2-copy-eligible, so publishing (or copying) a folder is
always V1 `folder/copy`, flag on or off. Its child copies hold **only** the
`file.format.original` row; no `file.format.archivematica.access` row is copied or created
later (still missing after 10+ min). Staging evidence: originals 96732–96735 each have an
access copy; their folder-publish copies 96736–96739 do not. A single file published via
the V2 copy (96740) gets its PDF access copy ~2 min later. Effect: DOCX/XLSX in a published
folder have no `pdfPreviewURL`, so the viewer shows the failure card; PDFs and images open
from their original. Backend-only — the client needs no change once the access copies exist.
Reported to backend on Slack 2026-10-09. In the 2026-10-15 meeting Cecilia said it may happen only on staging.
**Production works (Slack, 2026-10-19):** Robert published a folder from Web on production (7 types incl. DOCX/XLSX/GIF/TIFF); every copy had its own access copy within ~70 s (copies 2307652–2307658). Sergiu reported the mobile folder publish on production also worked that day. Earlier production checks fell inside the Archivematica pause for the DB upgrade (from 2026-10-15 ~00:52 CDT until 2026-10-16 afternoon), which held back access copies even for originals.
**Staging (Slack, 2026-10-26):** Cecilia reproduced it on staging but then saw it working, after an Archivematica deploy; she asked Android to try again.
**Staging re-test 2026-10-29 (Android, emulator): still broken.** Folder publish at 13:10 UTC (folder
53855 → published 54097): copies 97822–97826 (GIF, AVI, OGV, MP4, TIFF) still had only
`file.format.original`, `accessCopyStatus: processing`, after 22 min; their originals 97486–97490 have
access copies. A second publish at 13:12 UTC (folder 54095, a DOCX + an XLSX → published 54098) stayed
**empty** for 20 min: no children were copied at all (new symptom). The same two files copied through
V2 (`POST /v2/records/{id}/copies`, records 97820/97821) got access copies in ~2.5 min.

**Client fallback (VSP-1868, 2026-10-19):** QA on staging found 17 of 27 types failing in a
published folder (office/email, GIF/TIFF, AVI/OGV). When the viewer can't show a record, the
failure card now offers **"Open with…"**: it downloads the `file.format.original` row
(`downloadURL`, else `fileURL`) to `cache/open_with/<recordId>/` and opens it with
`ACTION_VIEW` — hidden where "Send a copy" is (Shares). Videos the WebView can't play (AVI,
Theora OGV) now reach the failure card through a JS bridge (`networkState 3` or
`videoWidth 0`); before, they showed a broken player and no card.

**401 divergence (deliberate)** — iOS treats a copy 401 as real session expiry
(`ignoreErrors=false` on writes; safety comes from their gate). Android's
`UnauthorizedInterceptor` never treats Stela-host 401s as expiry while
`treatStelaUnauthorizedAsSessionExpiry` is false, so a V2 copy 401 surfaces as an ordinary
error and can never log the user out — strictly safer, revisit with gap 7's switch.

## Record rename / metadata edit — PATCH /v2/records/{id} (VSP-1841, source-verified 2026-09-23)

The second V2 write on the file surface, and the first with a V1 failsafe. Verified against the
stela `main` source (`record/validators.ts`, `record/service.ts:patchRecord`,
`queries/update_record.sql`, `location/service.ts`, `queries/update_location.sql`,
`controller/update_record.test.ts`), iOS Development `4d0b3a63` (`RecordV2Endpoint.patchRecord`,
`FilesViewModel.canRenameViaStelaPatch` / `isInSessionArchive`, `FilePreviewViewModel.update`,
`LocnVO.toLocationInputPayload`, the three EditMetadata view models) and the published docs.
**Staging QA 2026-09-25 (Jira VSP-1841 comment 37493):** 11/11 flows pass: File Info name,
description, clear, date (V1 by design), location; rename; folder rename (V1); bulk
description, names, location; the forced-500 V1 failsafe. Every PATCH was read back through
`GET /v2/records/{id}` and matched what was sent. The session-archive gate was confirmed. Still
pending: the `locn` row-sharing probe, Shared With Me explicitly, and flag-off parity.
**One regression found and fixed (`feature/VSP-1841-qa-fixes`):** a V2 location write stores no
`countryCode` (the input schema has no such key and rejects unknown keys), so the reloaded
address lost "US" and kept a trailing comma. `LocationDTO` now decodes `country`, and
`LocnVO.getUIAddress()` falls back to `country` and joins only non-empty parts. As a result,
V2-written locations show the country name ("United States"), not the code.

**Request** — `PATCH api/v2/records/{recordId}`, bearer required (strict route: a bad header is
a 401), Editor+ on the record (403 otherwise), `Content-Type: application/json` +
`Request-Version: 2` (not read by stela; sent by convention). Body = the edited fields only,
`.unknown(false)` — any other key (`recordId`, `archiveNbr`, `folder_linkId`, `displayDate`,
`displayEndDate`, `altText`…) is a 400. Accepted keys:

| Key | Rule (validator) | Android |
|---|---|---|
| `displayName` | string, min 1, **not nullable** (`""`/`null` → 400) | rename, File Info name, bulk names; a blank name → not eligible → V1 |
| `description` | string or `null`; **`""` → 400** (Joi) | File Info, bulk description; a blank description is sent as `null` (clears) |
| `displayTime` | EDTF Level 2 (`@edtf-ts/core`) or `null` | File Info date, bulk date/time — EDTF Level 0 only; see "Display date/time" |
| `location` | object `{ name, sublocation, city, state, postalCode, country, latitude, longitude, altitudeMeters, precision, timezone }`, ≥ 1 key; `oxor` with `locationId` | File Info location, bulk location — iOS `toLocationInputPayload` key for key: `name ← displayName`, `sublocation ← "streetNumber streetName"`, `city ← locality`, `state ← adminOneName`, `country ← country`, `latitude`/`longitude` as numbers; empty values omitted. Bulk location sends `null` for the blank address fields (it replaces the address); the Choose coordinates sheet sends only `latitude`/`longitude` |
| `locationId` | integer or `null` (deprecated in the docs, still accepted) | never sent (iOS pins this) |

At least one key is required. Omitted keys keep their value (`COALESCE` in `update_record.sql`),
so a PATCH is a pure set of the named fields. **No batch form** — one request per record
(the batch flows send them serially, stopping at the first failure).

**Response** — `200 { data: <full V2 record> }` (ids as strings); neither platform decodes it.
Errors 400 (validation, body `{ error: "<Joi message>" }`), 401 (docs omit it), 403, 404, 500 —
body `{ error: … }`, not the documented `errors[]`. Parse by status only.

**Location semantics (source, `patchRecord`)** — with a `location` object stela looks up the
record's current `locnid`: none → `insertLocation` (new row); present → `updateLocation` on
**that row, in place, `COALESCE` per column** (an omitted key keeps the old location's value —
e.g. `postalCode`, or `name`/`country` when the geocoder returns none; `sublocation` is
split back into the legacy `streetnumber`/`streetname` columns and `city` is copied to
`locality`). `location.timezone` also writes `record.timezone`. The deprecated `locationId`
path only sets `record.locnid` — exactly what V1 `record/update` does with `LocnVO.locnId`.
Decision 2026-09-23 (Flavia): send the `location` object for iOS parity. The row-sharing
question is answered from the stela source in "Location — read + write": a V2 copy shares the
original's row; decision 2026-10-14 keeps the `location` object and reports it to backend.
`LocnVO` gained `displayName` and `country` (both on the V1 `locn/geomapLatLong` wire — iOS
decodes them) to fill `name`/`country`.

**Gate (client, both platforms — an acceptance criterion)** — `FileRepositoryImpl.isEligibleForStelaPatch`:
`StelaAuthState.isV2WriteEnabled && recordId > 0 && archiveId == prefsHelper.getCurrentArchiveId()`
(the **session's** selected archive, never the viewed one — iOS `isInSessionArchive` reads
`session.selectedArchive`), plus `type == FILE` for `Record` callers. Foreign records (Shared
With Me, other archives) stay V1 by the gate. The backend no longer forces this: a bearer-only
PATCH on a record in an Editor-shared folder answers **200** (staging, 2026-11-18, gap 7).
Batches (bulk names / description / location) ride V2 only when **every** record passes,
otherwise the whole batch runs V1 unchanged — **platform difference:** iOS's three batch flows
check only `recordId > 0 && !folder` (no archive check), a gap not copied. `isV2WriteEnabled`
(= `isV2ReadEnabled`, named for the write path) rather than the raw flag skips a doomed PATCH
after a rejected bearer (gap 8).

**Failure semantics — automatic V1 failsafe (iOS parity, confirmed in code).** Any V2 failure
(non-2xx incl. 401/403/400, IOException, a serial batch stopping mid-way) re-applies the
**same values** through the unchanged V1 `record/update` call with its unchanged body and
strings; the user sees an error only if V1 also fails. Safe because these PATCHes set values —
the opposite of the copy write, where a retry would duplicate. A V2 401 cannot log out
(`UnauthorizedInterceptor` is V1-host-scoped, `treatStelaUnauthorizedAsSessionExpiry` OFF); it
does set `isBearerRejected`, which is correct once the gate keeps foreign records away (a 401
then means a dead token). iOS: a PATCH 401 *does* post their session-expiry notification
(`ignoreErrors = false` on writes) — their safety comes from the gate alone.
**Dates and location retry on V1 too** (Flavia, 2026-10-16, reversing the 2026-10-13/14 no-retry
decision): every write keeps the failsafe. Known side effect for dates: the V1 retry writes the
legacy `displayDT`, so on a record that already has a `displayTime` the screen keeps showing the
old `displayTime` after a retried save.

**Post-edit refresh — unchanged from V1.** Listings refetch (`refreshCurrentFolder` / onResume,
already V2-gated); File Info and the bulk screens mutate the local `FileData` / `Record`. No
extra GET (iOS re-reads the record after a details-screen PATCH; Android's V1 never did).

**Which edits carry which fields (Android):** `updateRecords` (File Info and bulk description)
takes a `Set<IFileRepository.RecordField>` (`NAME`, `DESCRIPTION`, `DATE`) from the caller so the
V2 body carries only the edited fields — `FileInfoViewModel.saveChanges` computes the changed set
from its existing three comparisons, bulk description passes `{DESCRIPTION}`; `DATE` in the set adds
`displayTime` to the same PATCH. Bulk names call the intent-named
`renameRecords`; bulk date/time calls `updateRecordDates` (same gate, `{displayTime}` per record,
V1 `updateMultipleRecords` for ineligible batches and as the failsafe). The single rename and the two location methods are
single-intent and gate internally. The `location` body is built by
`LocnVO.toLocationInputJson()` in `ItemMapper`, next to its inverse `LocationDTO.toLocnVO()`.

**Stays V1 (listed):**
- **Display date/time** moved to V2 in VSP-1726 — see "Display date/time". Only date edits on
  records the gate rejects (foreign records, flag off, rejected bearer) still write V1 `displayDT`.
- **Folder rename** — `PATCH /v2/folders/{id}` has no `displayName` (see gap 4 / the status
  board); the rename dialog's folder branch is byte-identical to before.
- **Foreign records** by the gate (Shared With Me content, other archives) — opening the gate
  is a possible follow-up: share-permitted PATCHes succeed on staging since 2026-11-18 (gap 7).
- **Tags** (`tag/post`, `tag/DeleteTagLink`) — no V2 per-record tag route on either platform.

**Gate edge case to verify on staging (plan §4 pre-check):** on the Shares root listing a
`Record` is built from the `getShares` `ItemVO`, whose `archiveNbr` identifies the **share
counterpart** (VSP-1803 lesson); if `ItemVO.archiveId` behaves the same, by-me root rows fail
the gate and silently run V1 (safe), and with-me root rows must never pass it (a PATCH there
would 401 → V1 failsafe, but trip `isBearerRejected`). Records inside folders come from the
children read and carry the owning archive.

## Display date/time — `displayTime` read + write (VSP-1726, source-verified 2026-10-13)

Stage 0 of the EDTF work: data layer only, no UI change, no EDTF library. Sources: stela `main`
(`record/validators.ts`, `folder/validators.ts`, `update_record.sql`, `update_folder.sql`,
`get_records.sql`, `get_folders.sql`), web-app `main` @ `9e5cc00d` (`record.repo.ts`,
`folder.repo.ts`, `edit.service.ts`, `sidebar.component.ts`), iOS `Development` @ `c75a679d`.

**Wire.** `displayTime` is the raw EDTF column on records and folders (GET and PATCH), stored
verbatim, validated at Level ≤ 2, `null` clears, `""` → 400. It is **a separate column from the
legacy `displaydt`** that GET returns as `displayDate` (records) / `displayTimestamp` (folders); a
`displayTime` PATCH leaves `displaydt` unchanged (folder source; records to confirm live). The
time zone is `location.timezone` (free text, stored on `record.timezone` / `folder.timezone`);
sending it on an item with no `locn` row makes stela insert a row (empty again after `timezone: null`).
The zone lives on the record, not in the `locn` row: it survives `{"locationId": null}` and a
re-linked row, and `{"location":{"timezone":…}}` on a linked row keeps its other fields (live 2026-11-09).

**Web parity.** Web PATCHes only `{displayTime}` (no time zone), writes times as
`THH:MM:SS±HH:MM` with the device offset (never `Z`, never offset-less), and reads `displayTime`
first with a `displayDT` fallback. iOS Stage 1 (`feature/VSP-1725-iOS-EDTF`, PRs #607–#610) writes
`displayTime` + `location.timezone` through V2 and shows the time as written plus the zone's name;
Android follows it since VSP-1826.

**Read (Android).** `ItemDTO.displayTime` → `Record` / `RecordVO` / `FileData.displayTime`;
`ItemDTO.location.timezone` → `.timezone` on the same models (the children listing carries it too, so
the item menu needs no extra GET).
`DisplayDated.shownDate` (implemented by `Record` and `FileData`) = `displayTime.edtfToDisplayDate()`
?: `shownLegacyDate.utcToLocalDateTime()`, used by the list row, File Info, bulk Date/Time label, rename-by-date, local date sort and the
`toDisplayDate()` headers ("Oct. 23, 1985", "Oct. 1985" or "1985"). `displayDate` stays the **legacy UTC** value on purpose: V1 bodies (bulk
location, rename fallback, delete/move/copy) re-send it as `displayDT`. Legacy values are UTC on
both APIs (live 2026-10-20: V1 `displayDT` `2023-03-30T14:08:00` = V2 `displayDate`
`2023-03-30T14:08:00.000Z`), so they are converted to device local time only when shown.

| `displayTime` | Shown |
|---|---|
| `1985` / `1985-10` / `1985-10-23` | as is |
| `1985-10-23T17:00:00`, `…+03:00` (optional fraction) | `1985-10-23 17:00:00` — the clock as written, offset ignored (iOS, VSP-1826) |
| `…Z`, `….000Z` | a UTC moment, converted to device local time (`1985-10-23T23:30:00.000Z` → `1985-10-24 01:30:00` in Bucharest) |
| anything else (qualifiers, `X`, ranges, `..`, seasons, invalid dates) | the raw string |

`edtfToDisplayDate()` decodes through `EdtfConverter.decodeLevel0` (VSP-1765); `decodeWrittenTime`
gives the clock and the written offset to the sheet and the Info row (`Z` vs offset: `isUtcTime()`). `shownLegacyDate` is
`displayDate` unless the server switch **`edtf-date`** is on (`GET /api/v2/feature-flags`, public,
`{"items":[{"name":…}]}`; read once per process on the first foreground, last answer kept in prefs —
`ServerFeatureFlags`). On, no screen falls back to the legacy date (Web and iOS #607 parity). Off on
staging and production (live 2026-11-04).

**File Info Date row (VSP-1764).** `shownDate.toInfoRowDate()` re-formats that value: `1985` as is,
`October 1985`, `October 23, 1985`, `October 23, 1985 • 5:00 PM` (minutes always shown, also in lists);
anything else stays raw. Approximate and uncertain dates read `c. 1985`, `1985 ?`, `c. 1985 ?` on each
value, also on each side of a From/To range (VSP-1905); the Date label carries no words. After a time comes `shownZone` (VSP-1826, iOS `timeSuffix`): the record
zone's English short name when it is letters (`10:30 AM EDT`), else the offset in tz style (`+03`,
`+0530`); with no zone, the offset the string carries (`12:02 PM +02`); nothing for a `Z` time
without a zone.

**Write (Android, VSP-1765).** One sheet (`EditDateTimeFragment`) for the Info tab (pick-only, saved
through `updateRecords`), the item menu and bulk Edit Metadata (saved by the sheet through
`updateRecordDates`). Typed fields (`DateTimeEntry`) → `EdtfConverter.encode`: `1985`, `1985-10`,
`1985-10-23`, or a time with the **chosen zone's offset at that clock time**
(`1990-05-12T10:30:00-04:00` for New York; in a repeated hour the stored offset is kept when it fits,
else the earlier one; a skipped hour moves forward — `ZonedDateTime.ofLocal`), or **no offset without
a zone** (`1990-05-12T10:30:00`, iOS; VSP-1826 replaced the VSP-1765 device offset). Seconds always
written; offsets truncated to whole minutes.
A short year is padded (`85` → `0085`). A time is used only with a full date: with a year or year-month the time fields are greyed out and not sent (Flavia 2026-11-05; iOS sends an invalid `1985T17:00:00`). The V1 value (`displayDate`) is the same wall clock in UTC with
a missing month/day = 1 and a missing time = midnight (iOS), in the chosen zone (else device zone).

**Time zone (VSP-1826).** The sheet's zone row opens a list of the 418 zone.tab ids
(`TimeZoneCountryCodes.kt`, generated from tzdata 2026e like iOS; ICU's own list uses old names such
as `Asia/Calcutta`), grouped by region, sorted by offset at the entered clock then city; search by
city, country, generic name or offset (`+5`, `GMT-3`, `+0530`); "No time zone" pinned on top. The row
is disabled until a time is entered, and **hidden** when the save cannot go V2 (`canPatchOnV2`:
Shared With Me, other archives — V1 has no zone). Opening zone: the record's zone for one item
(Info tab, item menu); none for several files (no guess from the offset, Flavia 2026-11-09).
The body adds `"location":{"timezone":"Europe/Paris"}` when a zone goes with a time, and
`"timezone": null` when the zone the sheet opened with is removed or the date is cleared — but only
for items that had a zone (`putZone`), so no empty `locn` row is created. A date-only save leaves the
zone as it is (hidden). Location edits keep the zone (stored on the record).
**Clear** sends `{"displayTime": null}` and keeps the legacy value, so with `edtf-date` off the upload
date shows again (as on Web and iOS). Sent only when the date was edited. **Hidden for now**
(`FeatureFlags.allowsClearingDate = false`, 2026-11-11): no Clear row, and Save is disabled while
every field is empty, so no path sends `null` until the backend fills `displayTime` for all items.
The clear code stays for when the flag is turned on.

**Folder dates (VSP-1901, 2026-12-07).** Behind the server flag `folder-date-edit`
(`ServerFeatureFlags.editsFolderDates`; off on staging and production while the server changes a
folder's date when a file is added; staging builds force it on since 2026-12-16, to be removed
before a release). On: a folder's menu shows "Adjust date and time" after Rename
for users who can edit it, and a selection of several items with at least one folder gets the same
row in the selection menu (not at the Shares root). The sheet is the single-date sheet; a complex
date shows "Coming soon to mobile". Save: `updateRecordDates` with a folder in the list goes to
`patchDatesWithFolders` — one PATCH per item in order (`PATCH /v2/folders/{id}` for a folder,
`PATCH /v2/records/{id}` for a file), stops at the first failure, no V1 retry. A folder is sent for
any archive (`patchFolder(ownArchiveOnly = false)`; `canSaveDatesOnV2` is the matching check);
success = echoed `displayTime`. `location.timezone` is sent as for records. Staging 2026-12-07:
own folder 200, editor on a folder from another archive 200, zone on a folder 200. A failed save
shows the generic error in the sheet. At the Shares root the folder's date is read first
(`getFolderV2`).

**V1 failsafe for dates (2026-11-05).** V1 writes only `displayDT`, which no screen shows once an item
has a `displayTime` or `edtf-date` is on. After a V2 failure, the save retries on V1 only when no
selected item has a `displayTime` and `edtf-date` is off (`applyEditedDate`, decided before the edit);
otherwise it reports the error. V1 cannot clear, so a clear never goes to V1 (also for records the
gate rejects). Name, description and location keep the V1 retry.

**Still V1:** date edits on records the PATCH gate rejects (decision 2026-10-13, same split as
name/description).

**Shares top level shows the legacy date (live-verified 2026-10-14).** Both Shares tabs build their
top-level rows from V1 `share/getShares` (`Record(ItemVO, ArchiveVO)`). Its `ItemVOs` carry
`displayDT` and no `displayTime` key at all (V1 serializes its nulls, so the field is not in the V1
VO). A date written through V2 cannot show there until that listing moves to V2. Rows inside a
shared folder come from the V2 children listing and do show it.

**Legacy timestamps in V2 lists (live-verified 2026-10-14).** V2 children return `displayDate` /
`displayTimestamp` as `…T13:10:00.000Z`; the list mappers normalise them to UTC
`yyyy-MM-dd HH:mm:ss` with `toV1Timestamp()` like record detail, and rows show them in local time.

## Location — read + write (VSP-1864, source-verified 2026-10-14)

Stage 0 of the location work: data layer only, no UI change. Sources: stela `main` @ `0bd9f5d6`
(`location/validators.ts`, `location/service.ts`, `location/queries/update_location.sql`,
`record/service.ts`, `record/queries/update_record.sql`, `record/queries/copy_record.sql`,
`folder/validators.ts`, `folder/queries/update_folder.sql`, `get_records.sql`, `get_folders.sql`),
web-app `main` @ `9e5cc00d`, iOS `Development` @ `c75a679d`.

**Wire.** `location` input (records and folders): `name, sublocation, city, state, postalCode,
country` (strings), `latitude, longitude, altitudeMeters`, `precision`, `timezone` (string or
null); ≥ 1 key, unknown keys → 400, only `timezone` nullable, `""` → 400. Partial bodies merge
(`COALESCE` per column); no row → a new one is inserted, otherwise the linked row is updated in
place. GET (both kinds) returns `id, name, sublocation, city, state, postalCode, country,
latitude, longitude, altitudeMeters, precision, streetNumber, streetName, locality, county,
countryCode, displayName, timezone`; with no location every field is null (`id: null`).
**Clear:** records only, `{"locationId": null}` (sets `locnid = NULL`; the row is orphaned).
Folders have no `locationId` key and `locnid = COALESCE(:locationId, locnid)`, so a folder's
location cannot be cleared.

**Other clients.** Web writes location through V1 (`locn/geomapLatLong` → `locn/post` →
`record/update` / `folder/update`) and reads V2. iOS writes records through V2 with a V1
fallback, has no folder location and no clear. Both reverse-geocode through V1
`locn/geomapLatLong` — **stela has no V2 geocoding route**, so Android keeps it too (the profile
and milestone pickers share it; it is a lookup, not a save).

**Android.**
- **Read:** `LocationDTO.toLocnVO()` reads the legacy columns, which stela fills on every V2
  write (`sublocation` → street number + name, `city` → `locality`); `locality` falls back to
  `city` when empty. Web fills `city` and leaves `locality` null (live 2026-10-20, record 96770:
  `city "Cluj-Napoca"`, `locality null`, `countryCode null`), which is why a Web-set city was
  missing before the fallback. V1 reads (`record/get`, used when Search opens a record) send it
  in `LocnVO.city` too, so `LocnVO` decodes `city` and the address uses it when `locality` is
  empty (live 2026-10-20). The Info tab Location row shows the coordinates as decimal degrees
  (6 decimals) with a map and pin in the box; with an address and no coordinates it shows the
  address and no map; all-null → "Add coordinates…". Folders: `ItemDTO.location`
  is decoded by the children listing and `GET /v2/folders`; no `Record` field until a Stage 3
  screen needs one.
- **Write, coordinates (VSP-1766):** the Choose coordinates sheet (Info tab Location row) calls
  `updateRecordCoordinates(fileData, Coordinates?)`: one PATCH
  `{"location":{"latitude","longitude"}}`, or two nulls to clear. The address fields stay. No V1
  retry: a failed PATCH shows the alert "Error / Something went wrong. Please try again later."
  (VSP-1919; emulator, 2026-12-14, Save with the network off) (V1 cannot keep the address, see below).
  Text that is not a coordinate keeps Save on screen; Save or the keyboard's Done then shows
  "Coordinates not recognized" with the button "Edit coordinates", and the typed text stays
  (VSP-1919, app choice: the design leaves the trigger open; emulator 2026-12-14). Records
  the gate rejects save through V1 `record/update` with a `LocnVO` that holds only the
  coordinates, and V1 replaces the address with a looked-up one; clear on those shows the error.
- **Read, place and address (VSP-1862):** `LocationDTO` and `LocnVO` also decode `name`,
  `sublocation` and `postalCode`. `PlaceAddress.from(LocnVO)` builds the six texts, new field
  first, legacy column as fallback (`name ← displayName`, `sublocation ← street number + name`,
  `city ← locality`); `FileData.place` holds it, `null` when all six are empty and no precision is set. With the server
  flag `uncertain-locations` on (`ServerFeatureFlags.showsPlaceAndAddress`; the server flag was off
  on staging on 2026-12-15, so staging builds force it on until a release is prepared), the Location box shows a second line under the coordinates: the place name and
  "address, city, state postalCode, country", or "Add a place or address…". The coordinates line
  then shows coordinates only. Flag off: the box is unchanged. `precision` is decoded too
  (`approximate`, `uncertain`, `approximate-uncertain`, `unknown`, or `null`): approximate puts
  "Near" before the place name (before the address when there is no name), uncertain puts "(?)"
  after the address (after the name when there is no address), unknown shows "Unknown place or
  address" on the grey address line. "Near" and "(?)" on the name line are grey and the typed name is
  white (emulator, staging 2026-12-14).
- **Write, place and address (VSP-1862):** the place sheet (search → form → country list) calls
  `updateRecordPlace(fileData, PlaceAddress)`: one PATCH with all seven keys every time,
  `{"location":{"name","sublocation","city","state","postalCode","country","precision"}}`,
  `null` for an empty one, so Clear sends seven nulls. The form has three switches (Approximate,
  Uncertain, Unknown, Figma 2026-12-10). Unknown hides the fields, switches the other two off
  and saves `"precision":"unknown"` with six null texts (app choice; the design ticket leaves
  open whether Unknown clears the texts). Coordinates are not sent and stay. No V1 retry (V1 cannot
  clear a field); records the gate rejects show the generic error. Search uses the Google Places
  SDK (autocomplete with no type filter, then `NAME` + `ADDRESS_COMPONENTS`); a country code is
  shown as its name from `CountryCatalog`. The country list opens at the chosen country, and a
  new search starts at the top (VSP-1919). A search that fails after the member left the search
  screen shows no alert (not checked on screen). Emulator, staging 2026-12-09 (record 96686): name +
  street + city with three nulls → 200, shown after a reload; six nulls → 200, line back to the
  placeholder. Emulator, staging 2026-12-10: `approximate` → 200 and "Near Oldfarm" on the row;
  `unknown` with six nulls → 200, shown after a reload; `approximate-uncertain` → 400
  `"location.precision" must be one of [approximate, uncertain, unknown, null]` (stela takes the
  fifth value with PER-10927, in pull request that day). **Not verified:** the Places search (Google answers `9011` on debug builds: the
  key does not accept the debug certificate), and the bulk location save, which still replaces a
  saved place.
- **Write, bulk Edit Metadata:** one PATCH `{location}` per record with
  `toLocationInputJson(replacesAddress = true)`: blank `name, sublocation, city, state, country`
  and `postalCode` go as `null`, so nothing of the old address is left. V1 `record/update`
  failsafe kept (decision 2026-10-16). Records the gate rejects keep V1. The unlink step
  (`{"locationId": null}` first) used from 2026-10-20 was removed on 2026-12-09.
- **Live-verified on staging 2026-12-09 (record 98754):** latitude + longitude only → 200,
  address kept; two nulls → 200, coordinates null, address kept; on a record with no location →
  a new row with only the coordinates, and clearing leaves an all-null row; explicit nulls for
  `name, sublocation, city, state, postalCode` → 200, cleared. V1 `record/update` with the
  record's own `locnId` and new coordinates answers success and changes nothing; without
  `locnId` it writes a new row and replaces the address with a looked-up one. On the emulator
  (record 96686): set and clear each sent one PATCH, 200.
  Record addresses use `LocnVO.getRecordAddress()`: the country name, with the code only as a
  fallback (Web parity; V2 writes store no code, V1 writes do), so the text after a save matches
  a reload on both paths. Profile and milestones keep `getUIAddress()` (code first).
- **Plumbing, no caller until Stage 3:** `IFileRepository.updateFolderLocation` (`PATCH
  /v2/folders/{id}` `{location}`, same gate, success = `data.location.id` present, no V1) and
  `clearRecordLocation` (`{"locationId": null}`, same gate, no V1). Both folder writes share
  `patchFolder` with the folder date save, and keep the own-archive gate. No V1 failsafe: `FolderVO` has no location field.

**Backend gaps (source-read; a and b live-verified on staging 2026-10-15):** copy of record 96730
→ 97173 pointed at the same row 2584; a coordinates-only PATCH on the copy moved the original too
and kept the old city and state. Reported to backend on Slack 2026-10-15; filed by Cecilia as **PER-10864** "[stela] Location API bugs"
(2026-10-26, epic PER-10417, Open). Android worked around a and b for record writes from 2026-10-20 to 2026-12-09 (unlink first);
folders can't be unlinked, and other clients are still affected.

**Status 2026-11-18:** the backend fixed a and b — **PER-10879** and **PER-10880**, Done, release
`prod-2026-11-12` (Cecilia and Dan, Slack 2026-11-13): a copy gets its own location, and single
location fields can be cleared. c is **PER-10881**, in code review. PER-10864 was closed
2026-11-03 and split into these three.
**Live-verified on staging 2026-11-18 (Android session token):** a new copy of record 96730
(98754) got its own row (2669, original 2584). A coordinates-only PATCH on the old copy 97173,
which still shared row 2584, moved it to a new row (2670) and left the original unchanged;
omitted keys still keep their value (the city stayed). `{"location":{"city":null}}` on 98754
answered 200 and cleared `city` and `locality` in place (row 2669), the other fields kept.
So a field is cleared with an explicit `null`. Android dropped the unlink step on 2026-12-09
(see Write above).
- **a. Shared rows.** A V2 copy reuses the original's `locnid` (`copy_record.sql:142,208`), and a
  location PATCH updates that row in place, so editing a copy's location also moves the
  original's. Stela commit `3d6f6b97` notes the 1:1 schema (#746) is still pending. Likely on iOS too (same PATCH, not tested).
- **b. No field clear.** The merge keeps omitted keys and rejects `""`/`null`, so picking a new
  place without a street keeps the old street.
- **c. No folder clear** (above).

## Impact summary (updated 2026-07-31)

With the flag ON, nothing is known to break on Private Files any more: the **pending badge
undercount on FOLDER rows** (gap 2 below) was fixed by stela PR #849 (v0.95.0, 2026-09-02) —
**re-captured on staging 2026-09-21**: the Vacation folder item carries pending `shareId 2010`
on the children route and on `GET /v2/folders`. Everything else falls back to V1 or is handled in the app. What remains of
gaps 1 and 2 is one backend theme — *send complete share/badge data on children* — with
gap 2's concrete one-line filter ask already raised (2026-07-31); gap 1's `accessRole`
half was resolved by decoding the existing payload field (VSP-1802). Gaps 3–6 break
nothing today; they only block future migration tickets, and those surfaces simply stay
on V1.

## Known backend gaps (as of 2026-07-23)

Backend tickets (filed by Cecilia 2026-09-25, all in epic **PER-10752**, most planned for the
start of next quarter): PER-10798 (gap 8), PER-10799 (gap 7), PER-10800 (gap 5; closed 2026-11-25, work moved to PER-10942), PER-10801
(shared-by-me records, Shares root), PER-10802 (docs, spec-vs-reality table), PER-10803
(pagination).

1. **~~No per-item caller `accessRole`~~ — the accessRole half is DELIVERED:** shipped
   by the backend as **PER-10716** (stela PR #835, merged 2026-08-13; Jira Done), live
   on staging (capture 2026-08-14), decoded by Android since VSP-1802 — see its section.
   The earlier "missing" reports were accurate until that delivery. **What remains:**
   `shares[]` on descendants inside a shared tree is still incomplete (the hydration SQL
   only aggregates direct share rows), so the pending/share **badge** data on shared-tree
   children is thin — display-only impact, same theme as gap 2.
2. **V2 drops pending shares-to-archives on FOLDER items only — so the pending badge
   undercounts on folders.** *(Refined 2026-07-31 after backend follow-up + stela source
   verification; supersedes the earlier "in neither list for all items" wording.)*
   There are two kinds of "pending" share: an **email invite** (the person has no account
   yet) and a **share to an existing archive** (not accepted yet, e.g. via a restricted
   share link with auto-approve off + a request-access click). V1 sends both in one list
   (`ShareVOs`). On V2 the children route (`folder/service.ts:getFolderChildren`) hydrates
   the two item kinds through **different queries with different share filters**:
   - **record items** → `get_records.sql`: `share.status != 'status.generic.deleted'` —
     pending shares to archives **ARE included** in `shares[]` (with
     `status.generic.pending`). Confirmed by the backend on a live `/records` response
     and **verified live through the children call on staging (2026-07-31)**: record
     `faux-potted-cactus` (`folder_linkId 115428`, inside the Vacation folder) returns
     `{ id: 2187, status: status.generic.pending, accessRole: access.role.viewer }`;
   - **folder items** → `get_folders.sql`: `share.status = 'status.generic.ok'` —
     pending shares to archives are **EXCLUDED**;
   - `pendingShares[]` contains only **email invites** (`invite_share`) on both, and only
     for owner/manager callers.
   Our staging capture (2026-07-23, Vacation **folder**, `folder_linkId 115425`, pending
   `shareId 2010` present on V1 and absent on V2) and the backend's record example are
   both consistent with this split — and the folder side was **re-confirmed live in the
   same 2026-07-31 children capture** (the Vacation folder item still returns only its OK
   owner share; 2010 remains absent).
   **Android impact:** `ItemMapper.buildShares` already normalizes
   `status.generic.pending` inside `shares[]`, so record rows badge correctly today and
   folder rows will start working with **no app change** once the backend aligns the
   filter. **Ask (one line):** make `get_folders.sql` use the same
   `!= 'status.generic.deleted'` filter as `get_records.sql`. Fix needed before the
   production flag flip. **DELIVERED — PER-10738, stela PR #849** (merged 2026-09-02, in v0.95.0, prod the same
   evening; announced by Cecilia 2026-09-16): `get_folders.sql` now keeps every non-deleted
   share and `mapFolderRow` returns pending ones to callers **≥ Manager** (lower roles: `ok`
   only) — on `GET /folders` **and** on children folder items (same query + mapper). Records
   changed symmetrically: pending shares are now **hidden from callers below Manager** (they
   were always included before), so Editor/Curator members see fewer badge counts on record
   rows — no client change needed. **Re-captured 2026-09-21:** the Vacation folder item now
   carries `{ id: 2010, status: status.generic.pending, accessRole: access.role.viewer }` on
   the children route and on `GET /v2/folders` (Owner caller); the badge shows. Earlier
   captures for history: both sides live-verified on staging (2026-07-31, one
   children capture session): pending present on the record item, absent on the folder
   item.
3. **No V2 folder-creation endpoint** (`POST /v2/folders` does not exist) — folder creation
   stays on V1 `folder/post`. Blocks the folder-creation migration follow-up ticket.
4. **Folder PATCH** (`PATCH /v2/folders/{id}`) accepts no `sort` and no `displayName` in the
   published docs (re-read 2026-10-05). Sort saving shipped in VSP-1812 with the V1 fallback
   (see Folder sort above); folder rename stays V1.
5. **No V2 route from public-link ids to V2 ids** *(found in VSP-1810, raised with the
   backend 2026-08-06 — comment on VSP-1810)*. Public deep links carry the V1 address
   (`archiveNbr` + `folder_linkId`; record links carry `file_archive_nr`), while V2 is
   addressed by `folderId`/`recordId` — and the mapping lives only in the backend's
   database (the apps open these links today only because V1 `navigateMin` accepts the
   link's ids directly). Ask, preferred first: (a) a resolver
   (`folder_linkId → folderId`, ideally covering records too), or (b) `/children`
   accepting a `folderLinkId` address. Changing the URL format alone doesn't fix
   already-shared links. Blocks nothing today (V1 fallback); prerequisite for the V1
   navigation sunset, same bucket as the remaining `getPublicRoot` root discovery
   (foreign archives and public links; own-archive Public Files migrated in VSP-1839).
   **Fuller inventory (all workspaces swept, 2026-08-11):** this is one of FOUR V1
   link-address dependencies — see `docs/stela-v2-link-migration.md` for the complete
   picture (also record `archiveNbr → recordId`, share `token → shareLinkId`, and
   `archiveNbr →` public root `folderId`) and the ranked backend asks covering all four.
   **Filed as PER-10800 (2026-09-25):** a discussion ticket — a resolver, or a product
   decision to break old links. **Closed 2026-11-25 — the backend chose the resolver:
   PER-10942 "[stela] Create getId endpoint"** (open). It takes a `folder_linkId` or an
   `archiveNbr` and returns `{ itemType: record | folder, itemId }`. As written it covers
   the folder and record lookups; the share `token → shareLinkId` lookup and the
   public root by `archiveNbr` are not mentioned.
6. **No V2 search endpoint** *(confirmed during VSP-1806, 2026-08-11)*. The search query
   itself stays on V1 `POST search/folderAndRecord` (hard-capped at 10 results, no
   pagination) — neither the stela docs nor the merged iOS code have any V2 search
   route; iOS ships the identical V1 call. VSP-1806 migrated only the *drill-in from* a
   search result (possible because results already carry `folderId`); the query is the
   remaining V1 dependency on the search screen. Blocks nothing today; prerequisite for
   the V1 sunset, same bucket as `getShares` and root discovery. Future ticket once the
   backend exposes a search route — a chance to also lift the 10-result cap.
7. **401 is not reserved for session expiry — blocks moving logout detection to the
   Stela host** *(raised 2026-08-13, VSP-1803 follow-up discussion)*. Today Android
   detects session expiry only on the V1 host (`UnauthorizedInterceptor` matches
   `BASE_API_URL` alone) — which is exactly what makes V2 401s degrade safely to the
   V1 failsafe instead of logging the user out. When V1 is sunset that mechanism
   detects nothing: an expired session would never log out — every screen would just
   silently fail. The fix (option A) is to extend the interceptor to the Stela host;
   the code is already in place behind
   `FeatureFlags.treatStelaUnauthorizedAsSessionExpiry` (**default OFF in every
   build**, added 2026-08-13). **It must stay OFF until the backend reserves 401 for
   invalid/expired tokens and returns 403 for permission denials.** The example
   given to the backend was a bearer-only `PATCH /api/v2/records/{id}` on a
   shared-with-me (foreign-archive) record answering **401**. That 401 was never
   reproduced on Android (see the retest below). **Ask:** confirm or change the
   401/403 split across `/api/v2/*`; then the rollout is one boolean flip.
   **Backend answer (Slack, 2026-08-17, Liam): confirmed.** The intent is 401
   strictly for invalid tokens; a shared-record PATCH should answer **403**, or
   **no error at all when the share grants sufficient permissions** (so
   shared-record writes over bearer V2 are *intended* to work).
   **Retest (staging, 2026-11-18, Android session token):** bearer-only
   `PATCH /api/v2/records/71998` with `{"displayName": <current name>}` answers
   **200** — the record is in archive 2137, inside a folder shared with archive 2245
   as Editor. The backend reports 403 for a Viewer share and 200 for Editor
   (PER-10799 comment, 2026-11-13); the Viewer case is not checked from Android.
   The switch stays OFF until PER-10799 closes (it also covers the other endpoints)
   and gap 8 (PER-10798) ships. Fallback options below are moot unless
   that stalls: a token-refresh `Authenticator`
   (needs `/v2/idpuser/*` refresh support — unverified) or per-call exemption tags
   (iOS's `ignoreErrors` shape). Not urgent while any regularly-hit call is still V1
   (login, `getShares`, root discovery all are) — but a hard prerequisite for the V1
   sunset, same bucket as gaps 5–6. Enable-time note: with the switch ON the
   interceptor buffers every Stela response body to a `String` to inspect it (same
   as V1 today) — that includes the large single-page children listings, so keep it
   in mind for any future response-size profiling.
   **Filed as PER-10799 (2026-09-25):** 403 for permission denials on PATCH record, and
   check other endpoints for the same behavior.
8. **A Stela-rejected token makes My Files a silent empty folder** *(found 2026-09-18,
   staging emulator)*. Stela v0.97.0 (PR #871) honours FusionAuth `active: false`; a
   two-week-old token, unexpired by `exp`, got 401 on every authenticated V2 call while the
   V1 session stayed valid. Root discovery fell back to V1, but `/folders/{id}/children` has
   optional auth and answered `200 {"items": []}` for the anonymous caller: My Files rendered
   empty with no failsafe, Public Files still loaded because public content is what anonymous
   may see. Re-login fixed it.
   **Client guard (VSP-1842):** `StelaAuthState.isBearerRejected`, set by
   `UnauthorizedInterceptor` on any Stela 401 whose request carried a bearer, cleared when a
   root load's `/v2/archives` answers 2xx; every flag-gated V2 read runs V1 while set.
   Best-effort: a screen reached before any authenticated Stela call still trusts an empty
   answer, and any other Stela 401 on a bearer request also trips it. **V1 masks the problem until the V1
   sunset.**
   **Backend answer (Slack, 2026-09-18, Cecilia + Liam):** the anonymous 200 is intended (one
   route serves public and private content). Agreed split: missing bearer → public view,
   present-but-invalid bearer → 401. Liam suggested clients retry without the token on a 401
   in public spaces. Reply sent 2026-09-21 accepted the split. **Filed as PER-10798
   (2026-09-25), scheduled after the potholes work.**
   **Android intent (not yet told to backend):** no anonymous retry; a 401 with a bearer is an
   expired session → login, same as web, behind gap 7's switch. Pre-split exposures on our
   side: the share-token read also sends the bearer (`getFolderChildren(shareToken, …)`), and a
   logged-out client sends an empty `Authorization` header.

## Spec-vs-reality discrepancies found (do not trust these in the docs/tickets)

The four stela-docs items from the backend-asks artifact are filed as **PER-10802**
(2026-09-25). Its notes ask what the `/children` authorization item means, and call the
record-miss item a possible duplicate of PER-10798. Answered in Slack 2026-09-28 — it is not: a missing record answers
`200 {}` even with a valid token.

The `/children` authorization item: Liam asked (Slack, 2026-11-25) in what situation children
are left out of a 200. Answered 2026-11-26: a partial list with a valid token was **never
seen**. The statement comes from reading the children query, which filters items per caller,
so missing access gives a 200 without those items, not a 401 or 403. The only live case is
the invalid-token one (gap 8, PER-10798): `200` with an empty list. For the docs it is enough
to say that `/children` returns no error for missing access, only the items the caller may see.

| Doc/ticket claim | Reality |
|---|---|
| `itemType` discriminator | Present on staging (2026-07-23), but unused — both platforms discriminate by `recordId`/`folderId` presence (iOS models predate it) |
| `folderLinkId: integer` | Numeric **string** |
| `/folder/<id>/children` (singular, Jira) | Alias; use plural |
| Reliable `nextCursor`/`totalPages` | `nextCursor` stays set on the last page; `totalPages` correct since 2026-10-16 and used for the end (above) |
| Folder sort saved through `PATCH /v2/folders/{id}` (iOS #592, Android VSP-1812) | Docs list no `sort` on the PATCH body (2026-10-05) — saves fall back to V1 `folder/sort` |
| Uniform dotted enum values | Folders use short forms, records dotted |
| iOS gated by a "remote flag" | iOS's merged flag is a compile-time constant (Android mirrors: `FeatureFlags.useStelaMigration`) |
| iOS status board: Public Files nav = "VSP-1809, shipped in PR #574" | Merged code: drill-in shipped in **PR #573** (inheritance); PR #574 is **VSP-1787** (V2 root discovery). Board lags/mislabels |
| iOS artifacts: foreign public browsing "confirmed solvable, not yet wired" | Superseded — **PR #576** (merged 2026-07-29) wired it (drill-in V2, root stays V1 `getPublicRoot`) |
| iOS artifacts + old gap 1: "V2 children carry no per-child caller `accessRole`" | Was true when written — the field was delivered 2026-08-13 by PER-10716 (stela PR #835). Android decodes it since VSP-1802; iOS derives child roles by inheritance |
| PER-10716 folders-page test: `accessRole` = short `"viewer"` | Resolved 2026-08-20: stela **main** now emits the short form for the caller-level `accessRole` on folder/record/children responses (`resolveAccessRole` returns `ArchiveMembershipRole` — source-verified), but **staging still sends dotted** (live capture 2026-08-20) — the deploy is pending. Web adapted ahead of it (web-app PR #1139). Android is safe both ways: `fromStelaBackendValue`'s dot-tolerance parses both forms, and **released** Android builds don't decode the field at all (master's ItemDTO/RecordResponse/FolderResponse have no caller accessRole; Moshi drops unknown keys). `pendingShares[].accessRole` and `shares[].accessRole` are raw DB passthrough (dotted) — NOT routed through `resolveAccessRole`, so they don't change with this deploy; their parsers clamp unknowns to VIEWER anyway |
| Access map: "share-membership foreign content ✗ on V2" | Wrong for READS — inferred from a PATCH (a write). Reads authorize via the `access` table, descendants included; corrected 2026-08-14 |
| VSP-1788 ticket: "the call to change archives should return the rootFolderId" | It does not — live staging capture 2026-08-19 shows no root identity anywhere in the `archive/change` response; the source is `GET /v2/archives` `items[].rootFolderId` |
| Field-notes short-form example `root.private` for section roots | Wrong — live staging (2026-08-20) sends `private-root`/`public-root`/`app-root`, matching iOS's `FileType.fromV2` spellings. Android matches `type.folder.private-root` post-normalization (underscore tolerated), display name as safety net |
| Docs: `GET /folders` has no query parameters | `folderIds[]` required; **`pageSize` required on the plural route** (400 without), `cursor` optional — validators.ts (VSP-1842) |
| Docs: `shareSummary.status` enum `ok`/`pending`; `shareArchive{id, thumbUrl200, name}` | Wire status is raw dotted (`status.generic.*`); the archive object matches the docs — i.e. folder-route shares carry **no `archiveNumber`** |
| Docs: folder schema `id` only | Wire sends `folderId` **and** `id` (same value) |
| "Singular `/folder` is a byte-identical alias" (true for children) | **Not** for the batch read: singular takes no `pageSize` and returns no `pagination` |
| Status board: pending-invite read "= `GET /v2/folders?folderIds[]=`" | Code hits the **singular** `api/v2/folder` alias (no `pageSize`) |
| Docs: `GET /records/{id}` answers 401/404 | Code: `200 {}` on a miss or an unauthorized read; only 400 (bad query) and 500 are produced (VSP-1840, source) |
| Docs error body `{ errors: [{name, message}] }` | Code emits `{ error: … }` (`handleError.ts`) |
| Docs server URL `https://api.permanent.org/v2` | Routes are mounted at `/api/v2` (`app.ts`) |
| `Request-Version: 2` header (both clients send it) | Not a stela concept — no middleware reads it; harmless |
| Batch record read "not available" (assumed from iOS) | `GET /records?recordIds[]=&pageSize=` exists in docs and code (`pageSize` required); iOS never adopted it |
| Docs: record PATCH path param `id: integer`; `locationId` "deprecated" | Code: `recordId`, validated as a string; `locationId` still accepted (`Joi.number().integer()`), `oxor` with `location` (VSP-1841) |
| Docs: record PATCH `description: string`, `displayName: string` | `description` allows `null` but rejects `""`; `displayName` rejects both `""` and `null` (min 1) — pinned in `update_record.test.ts` |
| Docs: record PATCH errors 400/403/404/500 | Also 401 (strict bearer route); every body is `{ error: … }` |
| Status board (pre-VSP-1841): "shared-record PATCH currently 401s … foreign writes may open up" | Not reproduced on Android — staging answers 200 for an Editor share (2026-11-18, gap 7); the gate still keeps Android off that path |
| Record `thumbnailUrls` in the stela TS interface | Absent from the interface, present on the wire (SQL alias) |
| One timestamp format per response | Record fields `…T00:00:00.000Z`, `files[].createdAt` `…+00:00` |
| iOS preview and download pick the same rendition | iOS `DownloadManagerGCD.fileVO` still prefers `file.format.converted` while the preview plays the original; Android's one `FileData` feeds both, so no equivalent |
