# docs - index

| Path | What it is |
| --- | --- |
| `port-ledger.jsonl` | The port ledger: one row per file ported from FastMediaSorter, checked by `scripts/port-ledger/check-drift.ps1`. |
| `port-scope.json` | The port scope as data: which upstream files and string-key prefixes are watched, and the exclusions with their reasons; read by `scripts/port-ledger/check-scope.ps1`. |
| `port-decisions.jsonl` | The decisions not to port an in-scope upstream file or string key, with the reason, pinned to the upstream version; written by `scripts/port-ledger/record-decision.ps1`. |
| `reverse-port-baseline.md` | The initial dated destination baseline, known differences and their classifications, and the source hand-off process. |
| `local-divergence-decisions.jsonl` | Classifications of changed destination bytes, pinned to their SHA-256; written by `scripts/port-ledger/record-local-decision.ps1`. |
| `reverse-port-notices.jsonl` | Locally tracked candidates for FastMediaSorter, including their state and source ticket id after hand-off. |
| `design/IDENTITY.md`, `design/tokens.json` | The product identity the phone and the watch share (S0022): the rules and the mapping to both apps, and the one source of color tokens, type roles and group glyphs; checked by `scripts/design/check-tokens.ps1`. |
| `../assets/identity/README.md`, `../assets/identity/identity-manifest.json` | Artwork inventory, generator and SHA-256 for each product rendition (`PRODUCT-IDENTITY` 0.6). |
| `../scripts/store/` | Store graphics generator (`render-store-assets.ps1`) and repeatable Google Play listing screenshot capture/checker (`capture-play-screenshots.ps1` into `scripts/store/captures/`, `check-play-screenshots.ps1`, `PRODUCT-IDENTITY` rules 7 and 16). |
| `UI_CONFORMANCE.md` | Phone and Wear UI size profile, contract evidence, approved watch variant and migration exceptions. |
| `../phone/src/main/assets/help/help-map.json`, `../scripts/help/`, `../site/help/` | The in-app help (S0024, `CONTEXT-HELP`): the help map (one row per surface, shipped in the app), the page sources and generator (`scripts/help/render-help.ps1`) and the gate (`scripts/help/check-help-map.ps1`); the pages are render targets in the app's assets and on the site. The screenshots on the pages (S0032) come from the device run `scripts/help/capture-help.ps1` into `scripts/help/captures/`, and `scripts/help/check-help-captures.ps1` is their freshness gate. |
| `RELEASE.md` | The release procedure and the owner-only steps of the Google Play release. |
| `DOCS_SURFACES.md` | The ship-together surfaces manifest (S0020): every user-facing surface, its role (source or render target) and its locales, and what moves together per kind of change; checked by `scripts/docs/check-surfaces.ps1`. |
| `PARITY_MATRIX.md` | The phone-watch parity matrix (S0021): every information category and feature as a row with a phone and a watch cell in the FUNCTION-PARITY vocabulary; checked by `scripts/parity/check-matrix.ps1`. |
| `SECURITY_INVENTORY.md` | The permission inventory and the network-surface inventory that the privacy pages, the in-app wording and the Data safety answers render. |
| `github/social-preview-1280x640.png` | The repository's generated social preview. |

Local portfolio glue and store marketing files (`REPO-LAYOUT` 0.13 rules 8-9, outside the tracked `docs/` corpus):

- `../dev/BOOTSTRAP_HANDOFF.md` - origin record written when FastMediaSorter created the repository boundary.
- `../dev/DOCUMENT_REGISTRY.jsonl` - document registry of the maintained corpus (`scripts/docs/docs.config.json`, checked by `scripts/docs/check-docs.ps1`).
- `../dev/contracts/` - pointers to the shared contracts this product consumes (`README.md` is the register).
- `../dev/releases/` - local release ledger (`RELEASE-LEDGER` 0.5).
- `../publishing/play/listing/` - local Play listing text (`PLAY_LISTING.md`), Data safety answers (`PLAY_DATA_SAFETY.md`), release record (`PLAY_RELEASE_RECORD.md`), and rendered Play listing icon and feature graphic (`scripts/identity/build-identity.ps1`).
