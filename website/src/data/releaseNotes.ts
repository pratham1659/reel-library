export interface ReleaseNote {
  version: string
  date: string
  isLatest: boolean
  title: string
  summary: string
  categories: {
    category: string
    badgeColor: string
    items: {
      title: string
      description: string
    }[]
  }[]
}

export const releaseNotesData: ReleaseNote[] = [
  {
    version: 'v1.2.8',
    date: 'December 2026',
    isLatest: true,
    title: 'Folders Home View, Quick Folder Switcher, Swipe Navigation & Multi-Tag Search',
    summary: 'Adds curated folders with 2×2 preview cards and a compact [Folders | Reels] slider on Home, instant auto-routing for existing and newly shared reels, quick Folder Switcher dropdown plus left/right folder swiping (sidebar swipe-to-open disabled), multi-tag search with ANY/ALL matching, persistent screen state, visible Processing badges, and streamlined Ready badges.',
    categories: [
      {
        category: 'Folders & Navigation',
        badgeColor: 'bg-purple-500/10 text-purple-300 border-purple-500/30',
        items: [
          {
            title: 'Home [Folders | Reels] Slider & Collage Cards',
            description: 'Defaults to Folders view with 10 curated starter folders (including Content & Entertainment and Inbox), 2×2 recent thumbnail collages, reel counts, and full create/edit/delete support.'
          },
          {
            title: 'Auto-Routing & Clean General Tags',
            description: 'Locally auto-sorts existing reels with zero API cost, guides AI summarization to pick canonical folder tags, strictly routes Content-status reels into content folders, and supports moving reels manually anytime.'
          },
          {
            title: 'Folder Switcher Dropdown & Left/Right Swipe',
            description: 'Tap the active folder pill to jump directly to any folder, or swipe left/right between folders. Swipe-to-open on the sidebar drawer is disabled so gestures never collide.'
          }
        ]
      },
      {
        category: 'Search, State & Status Badges',
        badgeColor: 'bg-blue-500/10 text-blue-300 border-blue-500/30',
        items: [
          {
            title: 'Multi-Tag Search with ANY / ALL Matching',
            description: 'Select multiple tags simultaneously in both AI search and standard search with a Match: ANY / ALL toggle.'
          },
          {
            title: 'Persistent Home & Drawer State',
            description: 'Preserves search query, selected tags, folder, pagination window, and exact scroll position when opening a reel and navigating back.'
          },
          {
            title: 'Processing Badges & Cleaner Ready Status',
            description: 'Shows a visible Processing badge with spinner in the top-right corner of cards during ingestion or reprocessing, removes the Content filter chip, and displays Ready instead of Audio Not Available / Content badges in UI.'
          }
        ]
      },
      {
        category: 'API Rate-Limit & Cost Optimization',
        badgeColor: 'bg-emerald-500/10 text-emerald-300 border-emerald-500/30',
        items: [
          {
            title: 'Global Pacer, Retry-After & Smart Daily Quota Detection',
            description: 'Serializes cloud calls (2.5s min gap), honors exact Retry-After headers / "try again in Xs" messages, and fails fast on hard daily quota caps (TPD/RPD) instead of wasting retries.'
          },
          {
            title: 'Half the Calls & Lower Token Usage',
            description: 'Removes the duplicate Qwen transliteration call on Hindi reels, compacts folder catalogs in prompts, skips Whisper re-transcription when a valid transcript already exists, disables launch-time auto-reprocessing, and lowers default cloud token bounds.'
          },
          {
            title: 'Automatic Backup Failover & Graceful Saves',
            description: 'Automatically fails over to backup configured providers on 429 limits, auto-retries per-minute 429s via WorkManager, and preserves extracted metadata, caption, transcript, and folder even when daily limits hit.'
          }
        ]
      }
    ]
  },
  {
    version: 'v1.2.7',
    date: 'December 2026',
    isLatest: false,
    title: 'True In-App APK Installation & Permission Auto-Resume',
    summary: 'Restores true 1-tap in-app updates after downloading an APK in Settings: declares REQUEST_INSTALL_PACKAGES, checks Install Unknown Apps permission, guides the user directly to the system toggle if needed, and automatically launches the Android package installer upon returning.',
    categories: [
      {
        category: 'In-App Software Updates',
        badgeColor: 'bg-emerald-500/10 text-emerald-300 border-emerald-500/30',
        items: [
          {
            title: 'True In-App "Install Now" Flow',
            description: 'Restored REQUEST_INSTALL_PACKAGES and added UpdateManager.canRequestPackageInstalls() verification so tapping "Install Now" launches the Android package installer directly instead of silently closing.'
          },
          {
            title: 'Automatic Install Resume After Permission Grant',
            description: 'If "Install unknown apps" is not yet enabled, the app opens Android Settings directly and automatically starts installing the downloaded APK as soon as you return.'
          }
        ]
      }
    ]
  },
  {
    version: 'v1.2.6',
    date: 'December 2026',
    isLatest: false,
    title: 'Unified Tag + Content Search, Content Category & Filter, Sticky Date Header & 7-Day Auto-Cleanup',
    summary: 'Search now matches tags and content text simultaneously across the main vault and sidebar, introduces the new Content badge/filter with AI detection and manual toggle, pins the Home Screen date and Select/Delete header while scrolling, fixes tag input keyboard/system overlap, and automatically purges empty unsupported reels after 7 days.',
    categories: [
      {
        category: 'Search & Discovery',
        badgeColor: 'bg-blue-500/10 text-blue-300 border-blue-500/30',
        items: [
          {
            title: 'Unified Tag + Content Text Search',
            description: 'Typing any tag or multi-word query (such as "girl" or "girl workout") now searches tags, titles, summaries, takeaways, captions, transcripts, personal notes, and creator handles at the same time in both the main Vault and the sidebar drawer.'
          }
        ]
      },
      {
        category: 'Content Classification & Sidebar',
        badgeColor: 'bg-teal-500/10 text-teal-300 border-teal-500/30',
        items: [
          {
            title: 'New "Content" Status & Sidebar Filter',
            description: 'Added the "Content" filter right after "Ready" in the sidebar drawer and matching Teal status pills for reels without spoken audio or meaningful captions/talks, while keeping "Audio Not Available" for reels with useful caption summaries.'
          },
          {
            title: 'AI Detection, Self-Tag & Manual Toggle',
            description: 'AI summarization detects content-only clips automatically, tags Content reels with #Content, and adds a "Mark as Content" / "Unmark as Content" menu option on the Reel Detail screen.'
          },
          {
            title: '7-Day Automatic Cleanup for Empty Reels',
            description: 'Automatically removes unsupported or empty "no content available" reels older than 7 days while strictly preserving any reel that has a thumbnail, caption, transcript, takeaways, or user notes.'
          }
        ]
      },
      {
        category: 'Home Feed & Tag Editor Polish',
        badgeColor: 'bg-pink-500/10 text-pink-300 border-pink-500/30',
        items: [
          {
            title: 'Sticky Date & Select/Delete Header',
            description: 'The Home Screen date header (e.g. Today, Dec 4) and Select/Delete controls stay pinned at the top while scrolling and dynamically update to show the current visible date section.'
          },
          {
            title: 'Keyboard-Safe Manual Tag Input',
            description: 'Fixed vertical clipping and Android keyboard/navigation bar overlap on the Reel Detail manual tag field with proper IME padding, adjustResize, and clear placeholder guidance.'
          }
        ]
      }
    ]
  },
  {
    version: 'v1.2.5',
    date: 'November 2026',
    isLatest: false,
    title: 'Package Migration to com.reel_library.app, Security Hardening & Zero-Installer Heuristics',
    summary: 'Official transition to com.reel_library.app, home screen Groq API setup guide with direct settings routing, removal of REQUEST_INSTALL_PACKAGES for zero Play Protect false positives, strict TLS network security, triple APK signature schemes (v1, v2, v3), and SHA-256 integrity verification.',
    categories: [
      {
        category: 'Security & Distribution Hardening',
        badgeColor: 'bg-emerald-500/10 text-emerald-300 border-emerald-500/30',
        items: [
          {
            title: 'Zero-Installer Heuristic (Play Protect Ready)',
            description: 'Completely removed REQUEST_INSTALL_PACKAGES, delegating software updates safely through GitHub Releases in the user\'s browser to eliminate heuristic warning flags.'
          },
          {
            title: 'Strict TLS Network Security',
            description: 'Enforced android:usesCleartextTraffic="false" and network_security_config.xml to block all unencrypted HTTP traffic at the OS layer.'
          },
          {
            title: 'Triple APK Signature Schemes (v1 + v2 + v3)',
            description: 'Simultaneously signs JAR (v1), APK Scheme v2, and APK Scheme v3 for full sideloading verification across Android 7.0 through Android 15.'
          },
          {
            title: 'Automated CI/CD & SHA-256 Checksums',
            description: 'Releases are compiled through transparent GitHub Actions pipelines with SHA256SUMS.txt published alongside release binaries.'
          }
        ]
      },
      {
        category: 'Package Migration & Identity',
        badgeColor: 'bg-pink-500/10 text-pink-300 border-pink-500/30',
        items: [
          {
            title: 'Official com.reel_library.app Namespace',
            description: 'Fully migrated application ID, FileProvider authority, database migrations, and secure keys to com.reel_library.app with zero legacy traces.'
          }
        ]
      },
      {
        category: 'AI Guidance & Experience',
        badgeColor: 'bg-blue-500/10 text-blue-300 border-blue-500/30',
        items: [
          {
            title: 'Home Vault Groq API Setup Guide',
            description: 'Replaced empty state with an actionable step-by-step Groq API setup card, browser console link, and direct routing into Models & API Settings.'
          },
          {
            title: 'API Not Set & Unsupported Link Status Chips',
            description: 'Added amber "API Not Set" and orange "Not Supported Link" status chips across feeds, drawers, and detail screens with disposable alert dialogs.'
          }
        ]
      }
    ]
  },
  {
    version: 'v1.2.4',
    date: 'November 2026',
    isLatest: false,
    title: 'Privacy Policy Onboarding, Audio Handling, Native Files Export & 16 KB Alignment',
    summary: 'Introduces an onboarding Privacy Policy gate, intelligent handling for copyright-gated audio, native "Save to Files" vault backup export, 16 KB ELF page-alignment for Android 15, and dedicated Knowledge Drawer filters.',
    categories: [
      {
        category: 'Privacy & Security',
        badgeColor: 'bg-emerald-500/10 text-emerald-300 border-emerald-500/30',
        items: [
          {
            title: 'Privacy Policy Onboarding Screen',
            description: 'New users are welcomed with an explicit Privacy Policy gate affirming Zero Phone Permissions, Local Encrypted Vault storage, Bring Your Own Keys (BYOK), and Zero Telemetry.'
          },
          {
            title: 'Full Policy & Terms Dialog',
            description: 'A detailed 7-section Privacy Policy & Terms modal explaining client-side storage, encrypted credentials, and BYOK direct-to-provider routing.'
          }
        ]
      },
      {
        category: 'Vault Export & Knowledge Drawer',
        badgeColor: 'bg-amber-500/10 text-amber-300 border-amber-500/30',
        items: [
          {
            title: 'Native "Save to Files" Export',
            description: 'Integrated Android Storage Access Framework (CreateDocument), allowing one-tap direct saving of .zip backup archives into any local folder (Downloads, Documents, Drive, or SD Card).'
          },
          {
            title: 'Audio Not Available Drawer Filter',
            description: 'New sidebar filter chip with live counters specifically for reels with missing or copyright-blocked audio, while keeping caption summaries fully functional.'
          },
          {
            title: 'Instant Full Vault Count',
            description: 'Knowledge Drawer loads all reels directly from the Room database on first open, decoupled from main feed pagination.'
          }
        ]
      },
      {
        category: 'Media Extraction & Transcripts',
        badgeColor: 'bg-pink-500/10 text-pink-300 border-pink-500/30',
        items: [
          {
            title: 'Intelligent Audio & Copyright Detection',
            description: 'Detects reels where Instagram restricts media download or copyright-blocks licensed audio, extracting song and artist metadata and conserving AI quota.'
          },
          {
            title: 'Descriptive Transcript Explanations',
            description: 'Replaced generic labels with helpful, context-rich reasons and post caption references in Full Transcript, Reader Mode, and Reel Detail views.'
          },
          {
            title: 'Single-Line Whisper Status Container',
            description: 'Redesigned audio transcription loading indicator into a clean, single-line neumorphic status pill with progress spinner.'
          }
        ]
      },
      {
        category: 'Platform & Performance',
        badgeColor: 'bg-blue-500/10 text-blue-300 border-blue-500/30',
        items: [
          {
            title: '16 KB ELF Alignment (Android 15)',
            description: 'Upgraded MediaPipe GenAI engine to 0.10.24 with 16384-byte ELF segment alignment and uncompressed page packaging for Android 15 compatibility.'
          },
          {
            title: 'Multi-Status Distinct Color Palette',
            description: 'Assigned unique, high-contrast color palettes for every status (Ready, Audio Not Available, Queued, Extracting, Transcribing, Summarizing, Failed) across dark and light themes.'
          }
        ]
      },
      {
        category: 'AI Knowledge Synthesis',
        badgeColor: 'bg-purple-500/10 text-purple-300 border-purple-500/30',
        items: [
          {
            title: 'Dynamic & Detailed Actionable Takeaways',
            description: 'AI prompts no longer artificially force 5 points on brief reels and now extract every practical takeaway available on content-rich reels in full detail with exact tools, steps, and syntax.'
          },
          {
            title: 'Expanded Generation Tokens',
            description: 'Increased maximum token budget to 2,048 tokens across Groq, OpenAI, Claude, and local models to ensure extensive takeaways are never truncated.'
          }
        ]
      }
    ]
  },
  {
    version: 'v1.2.3',
    date: 'November 2026',
    isLatest: false,
    title: 'Data & Storage UI Polish & Groq Qwen Lock',
    summary: 'Pixel-perfect typography and alignment refinements across Data & Storage settings, alongside a strict model lock for Groq APIs.',
    categories: [
      {
        category: 'UI & Layout Polish',
        badgeColor: 'bg-pink-500/10 text-pink-300 border-pink-500/30',
        items: [
          {
            title: 'Data & Storage Alignment Polish',
            description: 'Refined typography and spacing across Data & Storage settings to prevent orphaned text lines. Universal Export subtitle optimized into a clean single line.'
          },
          {
            title: 'System Update Dual-Version Display',
            description: 'System Update dialog now displays both Current Version and Latest Version simultaneously across header badges and download status cards.'
          },
          {
            title: 'In-App Update Installation',
            description: 'Optimized package installer intent flags and enhanced user feedback for unknown source permissions and Google Play Protect verification.'
          }
        ]
      },
      {
        category: 'AI Engine Stability',
        badgeColor: 'bg-emerald-500/10 text-emerald-300 border-emerald-500/30',
        items: [
          {
            title: 'Groq Qwen Model Lock',
            description: 'Enforced dedicated qwen/qwen3.8-27b model usage across Groq inference pipelines without unintended model fallbacks.'
          }
        ]
      }
    ]
  },
  {
    version: 'v1.2.2',
    date: 'November 2026',
    isLatest: false,
    title: 'Offline Vault & Real-Time Telemetry',
    summary: 'A major milestone introducing live storage telemetry, direct in-app GitHub updates, and an updated brand identity.',
    categories: [
      {
        category: 'Vault & Storage',
        badgeColor: 'bg-pink-500/10 text-pink-300 border-pink-500/30',
        items: [
          {
            title: 'Universal Vault Export & Import',
            description: 'Export all transcripts, summaries, and audio archives directly into portable .zip files. Zero intermediary servers.'
          },
          {
            title: 'Real-Time Storage Breakdown',
            description: 'Accurate, live telemetry calculating real-time byte counts across audio files, transcripts, and SQLite database storage, replacing legacy mock estimates.'
          }
        ]
      },
      {
        category: 'Software Updates',
        badgeColor: 'bg-emerald-500/10 text-emerald-300 border-emerald-500/30',
        items: [
          {
            title: 'Direct In-App GitHub Updates',
            description: 'Switched the software update engine directly to GitHub Releases API. Obsolete Cloudflare Workers have been completely removed.'
          },
          {
            title: 'Daily Auto-Check with Safe Confirmation',
            description: 'The app checks for updates daily at startup, but never updates automatically without your explicit confirmation. You can review full release notes before confirming.'
          }
        ]
      },
      {
        category: 'Brand & UX',
        badgeColor: 'bg-amber-500/10 text-amber-300 border-amber-500/30',
        items: [
          {
            title: 'Vibrant Sunset Gradient & Modernized Identity',
            description: 'Original high-contrast sunset pink and purple gradient matching the official app icon, with the camera flash dot removed for clean branding.'
          },
          {
            title: 'Local On-Device LLM (Coming Soon)',
            description: 'Offline neural summarization via Gemma/Ollama is marked as Coming Soon in active development, complementing the live BYOK cloud engine.'
          }
        ]
      }
    ]
  }
]
