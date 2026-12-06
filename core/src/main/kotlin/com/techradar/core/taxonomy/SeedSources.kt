package com.techradar.core.taxonomy

import com.techradar.core.model.Reliability
import com.techradar.core.model.Source
import com.techradar.core.model.SourceEngine
import com.techradar.core.model.SourceKind
import java.net.URLEncoder

/**
 * Seed source catalogue. Every RSS endpoint here was probed live before shipping;
 * vendors that publish no feed (Anthropic, Mistral, xAI, DeepSeek…) are covered by
 * Google News RSS queries, which is also the mechanism used for newly discovered
 * companies. Sources that die later are detected by the health check and flagged,
 * never silently trusted.
 */
object SeedSources {

    private fun rss(
        id: String,
        name: String,
        homepage: String,
        endpoint: String,
        kind: SourceKind,
        reliability: Reliability,
        language: String,
        vararg topics: String,
    ) = Source(
        id = id,
        name = name,
        homepage = homepage,
        engine = SourceEngine.RSS,
        endpoint = endpoint,
        kind = kind,
        reliability = reliability,
        language = language,
        topics = topics.toList(),
    )

    private fun googleNews(id: String, name: String, query: String, vararg topics: String): Source {
        // Encode the query properly: raw quotes and spaces are not valid in a URL and
        // would fail URI validation and OkHttp alike.
        val encoded = URLEncoder.encode(query, "UTF-8")
        return Source(
        id = id,
        name = name,
        homepage = "https://news.google.com/search?q=$encoded",
        engine = SourceEngine.RSS,
        endpoint = "https://news.google.com/rss/search?q=$encoded&hl=en-US&gl=US&ceid=US:en",
        kind = SourceKind.AGGREGATOR,
        reliability = Reliability.ESTABLISHED,
        language = "en",
        topics = topics.toList(),
        notes = "Google News query: $query",
        )
    }

    val all: List<Source> = listOf(
        // ── AI labs and providers ─────────────────────────────────────────────
        rss("openai", "OpenAI", "https://openai.com", "https://openai.com/news/rss.xml", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "ai-models", "ai-code", "ai-reasoning"),
        // deepmind.google/blog/rss.xml returns an empty channel now, so the lab is tracked
        // through a Google News query instead of shipping a feed that yields nothing.
        googleNews("deepmind-news", "Google DeepMind (news)", "Google DeepMind", "ai-models", "ai-reasoning", "science"),
        rss("googleai", "Google AI Blog", "https://blog.google/technology/ai/", "https://blog.google/technology/ai/rss/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "ai-models", "ai-image-video"),
        rss("huggingface", "Hugging Face", "https://huggingface.co/blog", "https://huggingface.co/blog/feed.xml", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "ai-models", "oss-projects", "ai-local"),
        rss("nvidia-blog", "NVIDIA Blog", "https://blogs.nvidia.com", "https://blogs.nvidia.com/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "hardware-gpu", "ai-infra"),
        googleNews("anthropic-news", "Anthropic (news)", "Anthropic Claude", "ai-models", "ai-agents"),
        googleNews("mistral-news", "Mistral AI (news)", "Mistral AI", "ai-models"),
        googleNews("xai-news", "xAI (news)", "xAI Grok", "ai-models"),
        googleNews("deepseek-news", "DeepSeek (news)", "DeepSeek model", "ai-models", "ai-reasoning"),
        googleNews("qwen-news", "Qwen (news)", "Alibaba Qwen model", "ai-models", "ai-local"),
        googleNews("meta-ai-news", "Meta AI (news)", "Meta Llama model", "ai-models", "ai-local"),
        googleNews("cohere-news", "Cohere (news)", "Cohere AI", "ai-models", "ai-infra"),
        googleNews("perplexity-news", "Perplexity (news)", "Perplexity AI", "ai-models", "ai-agents"),
        googleNews("ai-free-offers", "AI Free Tiers & Credits", "\"free tier\" OR \"free credits\" AI API", "offers", "ai-infra"),
        rss("techcrunch-ai", "TechCrunch AI", "https://techcrunch.com/category/artificial-intelligence/", "https://techcrunch.com/category/artificial-intelligence/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "ai-models", "products"),
        rss("verge-ai", "The Verge AI", "https://www.theverge.com/ai-artificial-intelligence", "https://www.theverge.com/rss/ai-artificial-intelligence/index.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "ai-models", "products"),
        rss("mit-tr", "MIT Technology Review", "https://www.technologyreview.com", "https://www.technologyreview.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "science", "ai-models"),

        // ── Hardware ─────────────────────────────────────────────────────────
        // The /feeds/all alias redirects and one hop is plain http, which the app refuses;
        // /feeds/news serves the same 50 items directly over TLS.
        rss("tomshardware", "Tom's Hardware", "https://www.tomshardware.com", "https://www.tomshardware.com/feeds/news", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-cpu", "hardware-gpu", "hardware-pc"),
        rss("phoronix", "Phoronix", "https://www.phoronix.com", "https://www.phoronix.com/rss.php", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-linux", "hardware-cpu", "hardware-gpu"),
        rss("wccftech", "Wccftech", "https://wccftech.com", "https://wccftech.com/feed/", SourceKind.NEWS, Reliability.COMMUNITY, "en", "hardware-cpu", "hardware-gpu"),
        rss("gsmarena", "GSMArena", "https://www.gsmarena.com", "https://www.gsmarena.com/rss-news-reviews.php3", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-mobile"),
        rss("techpowerup", "TechPowerUp", "https://www.techpowerup.com", "https://www.techpowerup.com/rss/news", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-gpu", "hardware-cpu"),
        rss("servethehome", "ServeTheHome", "https://www.servethehome.com", "https://www.servethehome.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-pc", "cloud", "hardware-network"),
        rss("storagereview", "StorageReview", "https://www.storagereview.com", "https://www.storagereview.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-storage"),
        rss("xda", "XDA Developers", "https://www.xda-developers.com", "https://www.xda-developers.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-mobile", "os-android"),
        rss("androidauthority", "Android Authority", "https://www.androidauthority.com", "https://www.androidauthority.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-mobile", "os-android"),
        rss("9to5mac", "9to5Mac", "https://9to5mac.com", "https://9to5mac.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-apple", "hardware-mobile"),
        rss("apple-newsroom", "Apple Newsroom", "https://www.apple.com/newsroom/", "https://www.apple.com/newsroom/rss-feed.rss", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "os-apple", "hardware-mobile"),
        rss("arstechnica", "Ars Technica", "https://arstechnica.com", "https://feeds.arstechnica.com/arstechnica/technology-lab", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "science"),

        // ── Cybersecurity ────────────────────────────────────────────────────
        rss("bleepingcomputer", "BleepingComputer", "https://www.bleepingcomputer.com", "https://www.bleepingcomputer.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-vulns", "security-breaches"),
        rss("krebs", "Krebs on Security", "https://krebsonsecurity.com", "https://krebsonsecurity.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-breaches", "security-tools"),
        rss("hackernews-sec", "The Hacker News", "https://thehackernews.com", "https://feeds.feedburner.com/TheHackersNews", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-vulns", "security-breaches"),
        rss("cisa-advisories", "CISA Advisories", "https://www.cisa.gov/news-events/cybersecurity-advisories", "https://www.cisa.gov/cybersecurity-advisories/all.xml", SourceKind.SECURITY_DB, Reliability.OFFICIAL, "en", "security-vulns"),
        rss("projectzero", "Google Project Zero", "https://googleprojectzero.blogspot.com", "https://googleprojectzero.blogspot.com/feeds/posts/default", SourceKind.RESEARCH, Reliability.OFFICIAL, "en", "security-vulns", "security-tools"),
        rss("ars-security", "Ars Technica Security", "https://arstechnica.com/security/", "https://arstechnica.com/security/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-breaches", "security-crypto"),
        rss("register-security", "The Register Security", "https://www.theregister.com/security/", "https://www.theregister.com/security/headlines.atom", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-vulns"),

        // ── Operating systems & kernel ───────────────────────────────────────
        rss("kernel", "Linux Kernel Releases", "https://www.kernel.org", "https://www.kernel.org/feeds/kdist.xml", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "os-linux", "oss-projects"),
        rss("lwn", "LWN.net", "https://lwn.net", "https://lwn.net/headlines/rss", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-linux", "security-vulns"),
        rss("ubuntu", "Ubuntu Blog", "https://ubuntu.com/blog", "https://ubuntu.com/blog/feed", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "os-linux", "cloud"),
        rss("fedora", "Fedora Magazine", "https://fedoramagazine.org", "https://fedoramagazine.org/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "os-linux", "oss-projects"),
        rss("windows-blog", "Windows Blog", "https://blogs.windows.com", "https://blogs.windows.com/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "os-windows", "products"),
        rss("android-devs", "Android Developers Blog", "https://android-developers.googleblog.com", "https://android-developers.googleblog.com/feeds/posts/default", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "os-android", "dev-tools"),
        rss("apple-devs", "Apple Developer News", "https://developer.apple.com/news/", "https://developer.apple.com/news/rss/news.rss", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "os-apple", "dev-tools"),

        // ── Open source & developer ecosystem ────────────────────────────────
        rss("github-blog", "GitHub Blog", "https://github.blog", "https://github.blog/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "oss-projects", "dev-tools"),
        rss("github-changelog", "GitHub Changelog", "https://github.blog/changelog/", "https://github.blog/changelog/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "dev-tools", "oss-projects"),
        rss("changelog", "Changelog", "https://changelog.com", "https://changelog.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "dev-tools", "oss-projects"),

        // ── Apps & desktop software (official newsrooms and release channels) ──
        // Consumer and productivity apps across Android, iOS, Windows, macOS and Linux.
        // Every endpoint below served valid XML/Atom when the catalogue was probed.
        rss("workspace-updates", "Google Workspace Updates", "https://workspaceupdates.googleblog.com/", "https://workspaceupdates.googleblog.com/feeds/posts/default", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "cloud", "products"),
        rss("microsoft-365", "Microsoft 365 Blog", "https://www.microsoft.com/en-us/microsoft-365/blog/", "https://www.microsoft.com/en-us/microsoft-365/blog/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "os-windows", "products"),
        rss("windows-insider", "Windows Insider Blog", "https://blogs.windows.com/windows-insider/", "https://blogs.windows.com/windows-insider/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "os-windows"),
        rss("chrome-releases", "Chrome Releases", "https://chromereleases.googleblog.com/", "https://chromereleases.googleblog.com/feeds/posts/default", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "products", "security-vulns"),
        rss("mozilla-blog", "Firefox Blog", "https://www.firefox.com/en-US/blog/", "https://www.firefox.com/en-US/blog/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "security-crypto"),
        rss("jetbrains-blog", "JetBrains Blog", "https://blog.jetbrains.com/", "https://blog.jetbrains.com/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "dev-tools"),
        rss("spotify-newsroom", "Spotify Newsroom", "https://newsroom.spotify.com/", "https://newsroom.spotify.com/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "products"),
        rss("youtube-blog", "YouTube Blog", "https://blog.youtube/", "https://blog.youtube/rss/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "products"),
        rss("signal-blog", "Signal Blog", "https://signal.org/blog/", "https://signal.org/blog/rss.xml", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "security-crypto"),
        rss("discord-blog", "Discord Blog", "https://discord.com/blog", "https://discord.com/blog/rss.xml", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps"),
        rss("notion-releases", "Notion Releases", "https://www.notion.com/releases", "https://www.notion.com/releases/rss.xml", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "products"),
        rss("slack-blog", "Slack Blog", "https://slack.com/blog", "https://slack.com/blog/rss", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "products"),
        rss("dropbox-blog", "Dropbox Blog", "https://blog.dropbox.com/", "https://blog.dropbox.com/feed", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "cloud"),
        rss("opera-news", "Opera News", "https://blogs.opera.com/news/", "https://blogs.opera.com/news/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps"),
        rss("vivaldi-blog", "Vivaldi Blog", "https://vivaldi.com/blog/", "https://vivaldi.com/blog/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps"),
        rss("edge-dev", "Microsoft Edge Dev Blog", "https://blogs.windows.com/msedgedev/", "https://blogs.windows.com/msedgedev/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "dev-tools"),
        rss("vscode-releases", "VS Code Releases", "https://github.com/microsoft/vscode", "https://github.com/microsoft/vscode/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "dev-tools"),
        rss("blender-releases", "Blender Releases", "https://github.com/blender/blender", "https://github.com/blender/blender/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("obs-releases", "OBS Studio Releases", "https://github.com/obsproject/obs-studio", "https://github.com/obsproject/obs-studio/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("vlc-releases", "VLC Releases", "https://github.com/videolan/vlc", "https://github.com/videolan/vlc/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("telegram-desktop-releases", "Telegram Desktop Releases", "https://github.com/telegramdesktop/tdesktop", "https://github.com/telegramdesktop/tdesktop/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("signal-android-releases", "Signal Android Releases", "https://github.com/signalapp/Signal-Android", "https://github.com/signalapp/Signal-Android/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "security-crypto", "os-android"),
        rss("bitwarden-releases", "Bitwarden Releases", "https://github.com/bitwarden/clients", "https://github.com/bitwarden/clients/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "security-tools"),
        rss("powertoys-releases", "PowerToys Releases", "https://github.com/microsoft/PowerToys", "https://github.com/microsoft/PowerToys/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "os-windows"),
        rss("terminal-releases", "Windows Terminal Releases", "https://github.com/microsoft/terminal", "https://github.com/microsoft/terminal/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "os-windows", "dev-tools"),
        rss("nextcloud-desktop-releases", "Nextcloud Desktop Releases", "https://github.com/nextcloud/desktop", "https://github.com/nextcloud/desktop/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "cloud", "oss-projects"),
        rss("jellyfin-releases", "Jellyfin Releases", "https://github.com/jellyfin/jellyfin", "https://github.com/jellyfin/jellyfin/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("immich-releases", "Immich Releases", "https://github.com/immich-app/immich", "https://github.com/immich-app/immich/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("krita-releases", "Krita Releases", "https://github.com/KDE/krita", "https://github.com/KDE/krita/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("gimp-releases", "GIMP Releases", "https://github.com/GNOME/gimp", "https://github.com/GNOME/gimp/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("keepassxc-releases", "KeePassXC Releases", "https://github.com/keepassxreboot/keepassxc", "https://github.com/keepassxreboot/keepassxc/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "security-tools"),
        rss("rustdesk-releases", "RustDesk Releases", "https://github.com/rustdesk/rustdesk", "https://github.com/rustdesk/rustdesk/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),
        rss("localsend-releases", "LocalSend Releases", "https://github.com/localsend/localsend", "https://github.com/localsend/localsend/releases.atom", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "apps", "oss-projects"),

        // ── Gaming ───────────────────────────────────────────────────────────
        rss("eurogamer", "Eurogamer", "https://www.eurogamer.net", "https://www.eurogamer.net/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),
        rss("pcgamer", "PC Gamer", "https://www.pcgamer.com", "https://www.pcgamer.com/rss/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming", "hardware-pc"),
        rss("rps", "Rock Paper Shotgun", "https://www.rockpapershotgun.com", "https://www.rockpapershotgun.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),

        // ── Cloud, infra & protocols ─────────────────────────────────────────
        rss("aws", "AWS News Blog", "https://aws.amazon.com/blogs/aws/", "https://aws.amazon.com/blogs/aws/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "cloud", "ai-infra"),
        rss("azure", "Azure Blog", "https://azure.microsoft.com/blog/", "https://azure.microsoft.com/en-us/blog/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "cloud"),
        rss("gcloud", "Google Cloud Blog", "https://cloudblog.withgoogle.com", "https://cloudblog.withgoogle.com/rss/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "cloud", "ai-infra"),
        rss("cloudflare", "Cloudflare Blog", "https://blog.cloudflare.com", "https://blog.cloudflare.com/rss/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "cloud", "protocols", "security-crypto"),
        rss("kubernetes", "Kubernetes Blog", "https://kubernetes.io/blog/", "https://kubernetes.io/feed.xml", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "cloud", "oss-projects"),
        rss("docker", "Docker Blog", "https://www.docker.com/blog/", "https://www.docker.com/blog/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "cloud", "dev-tools"),
        rss("apnic", "APNIC Blog", "https://blog.apnic.net", "https://blog.apnic.net/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "protocols", "hardware-network"),
        rss("theregister", "The Register", "https://www.theregister.com", "https://www.theregister.com/headlines.atom", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "cloud"),

        // ── Science & research ───────────────────────────────────────────────
        rss("sciencedaily", "ScienceDaily Tech", "https://www.sciencedaily.com", "https://www.sciencedaily.com/rss/top/technology.xml", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "science"),
        rss("physorg", "Phys.org Technology", "https://phys.org", "https://phys.org/rss-feed/technology-news/", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "science", "hardware-cpu"),

        // ── Multilingual coverage (translated for the reader) ────────────────
        rss("aitnews", "AIT News", "https://aitnews.com", "https://aitnews.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "ar", "ai-models", "products"),
        rss("techwd", "عالم التقنية", "https://www.tech-wd.com", "https://www.tech-wd.com/wd/feed/", SourceKind.NEWS, Reliability.COMMUNITY, "ar", "hardware-mobile", "products"),
        rss("heise", "heise online", "https://www.heise.de", "https://www.heise.de/rss/heise-atom.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "de", "security-vulns", "hardware-pc"),
        rss("xataka", "Xataka", "https://www.xataka.com", "https://www.xataka.com/feedburner.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "es", "hardware-mobile", "products"),
        rss("ghacks", "gHacks", "https://www.ghacks.net", "https://www.ghacks.net/feed/", SourceKind.NEWS, Reliability.COMMUNITY, "en", "os-windows", "dev-tools"),

        // ── Vendor security bulletins & research desks ───────────────────────
        rss("msrc-blog", "Microsoft Security", "https://www.microsoft.com/en-us/security/blog/", "https://www.microsoft.com/en-us/security/blog/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "security-vulns", "os-windows"),
        // The blogspot feed 302s to an http:// feedburner address; point at the https
        // feedburner endpoint directly so no TLS-downgrade redirect is ever followed.
        rss("google-sec-blog", "Google Online Security", "https://security.googleblog.com", "https://feeds.feedburner.com/GoogleOnlineSecurityBlog", SourceKind.RESEARCH, Reliability.OFFICIAL, "en", "security-vulns", "security-crypto"),
        rss("talos", "Cisco Talos", "https://blog.talosintelligence.com", "https://blog.talosintelligence.com/rss/", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "security-vulns", "security-breaches"),
        rss("sans-isc", "SANS ISC", "https://isc.sans.edu", "https://isc.sans.edu/rssfeed.xml", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "security-vulns", "security-tools"),
        rss("ubuntu-security", "Ubuntu Security Notices", "https://ubuntu.com/security/notices", "https://ubuntu.com/security/notices/rss.xml", SourceKind.SECURITY_DB, Reliability.OFFICIAL, "en", "security-vulns", "os-linux"),
        rss("the-record", "The Record", "https://therecord.media", "https://therecord.media/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-breaches", "security-vulns"),
        rss("trailofbits", "Trail of Bits", "https://blog.trailofbits.com", "https://blog.trailofbits.com/feed/", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "security-tools", "security-crypto"),

        // ── Operating system releases & communities ──────────────────────────
        rss("osnews", "OSNews", "https://www.osnews.com", "https://www.osnews.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-linux", "os-other"),
        rss("9to5linux", "9to5Linux", "https://9to5linux.com", "https://9to5linux.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-linux", "oss-projects"),
        rss("distrowatch", "DistroWatch", "https://distrowatch.com", "https://distrowatch.com/news/dw.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-linux", "os-other"),
        rss("arch-news", "Arch Linux News", "https://archlinux.org/news/", "https://archlinux.org/feeds/news/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "os-linux"),

        // ── Silicon, storage, embedded & printers ────────────────────────────
        rss("semianalysis", "SemiAnalysis", "https://semianalysis.com", "https://semianalysis.com/feed/", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "hardware-cpu", "ai-infra"),
        rss("blocksandfiles", "Blocks & Files", "https://blocksandfiles.com", "https://blocksandfiles.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-storage", "cloud"),
        rss("hackaday", "Hackaday", "https://hackaday.com", "https://hackaday.com/feed/", SourceKind.COMMUNITY, Reliability.COMMUNITY, "en", "hardware-iot", "dev-tools"),
        rss("cnx-software", "CNX Software", "https://www.cnx-software.com", "https://www.cnx-software.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-iot", "hardware-cpu"),
        rss("liliputing", "Liliputing", "https://liliputing.com", "https://liliputing.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-pc", "hardware-mobile"),
        rss("cisco-blogs", "Cisco Blogs", "https://blogs.cisco.com", "https://blogs.cisco.com/feed", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "hardware-network", "security-vulns"),
        rss("prusa-blog", "Prusa Research", "https://blog.prusa3d.com", "https://blog.prusa3d.com/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "hardware-printer"),
        rss("bambu-blog", "Bambu Lab", "https://blog.bambulab.com", "https://blog.bambulab.com/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "hardware-printer"),
        rss("sammobile", "SamMobile", "https://www.sammobile.com", "https://www.sammobile.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-mobile", "os-android"),
        rss("phonearena", "PhoneArena", "https://www.phonearena.com", "https://www.phonearena.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-mobile"),

        // ── Console platforms & engines ──────────────────────────────────────
        rss("playstation-blog", "PlayStation Blog", "https://blog.playstation.com", "https://blog.playstation.com/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "gaming"),
        rss("xbox-wire", "Xbox Wire", "https://news.xbox.com", "https://news.xbox.com/en-us/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "gaming"),
        rss("godot", "Godot Engine", "https://godotengine.org", "https://godotengine.org/rss.xml", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "gaming", "oss-projects"),

        // ── Independent AI analysis ──────────────────────────────────────────
        rss("simonw", "Simon Willison", "https://simonwillison.net", "https://simonwillison.net/atom/everything/", SourceKind.COMMUNITY, Reliability.COMMUNITY, "en", "ai-models", "ai-local"),
        rss("the-decoder", "The Decoder", "https://the-decoder.com", "https://the-decoder.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "ai-models", "ai-benchmark"),

        // ── Cloud native & research press ────────────────────────────────────
        rss("cncf", "CNCF", "https://www.cncf.io", "https://www.cncf.io/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "cloud", "oss-projects"),
        rss("quanta", "Quanta Magazine", "https://www.quantamagazine.org", "https://www.quantamagazine.org/feed/", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "science"),
        rss("ieee-spectrum", "IEEE Spectrum", "https://spectrum.ieee.org", "https://spectrum.ieee.org/feeds/feed.rss", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "science", "hardware-cpu"),

        // ── Vendor & company tracking (no feed exists for these) ────────────
        googleNews("intel-news", "Intel (news)", "Intel processor", "hardware-cpu", "products"),
        googleNews("amd-news", "AMD (news)", "AMD Ryzen", "hardware-cpu", "hardware-gpu"),
        googleNews("qualcomm-news", "Qualcomm (news)", "Qualcomm Snapdragon", "hardware-mobile", "hardware-cpu"),
        googleNews("samsung-news", "Samsung (news)", "Samsung semiconductor", "hardware-storage", "hardware-mobile"),
        googleNews("tsmc-news", "TSMC & ASML (news)", "TSMC ASML chip", "hardware-cpu", "science"),
        googleNews("arm-riscv-news", "Arm & RISC-V (news)", "Arm RISC-V processor", "hardware-cpu", "hardware-iot"),
        googleNews("printer-news", "Printer Vendors (news)", "Epson Canon printer", "hardware-printer"),
        googleNews("valve-news", "Valve & Steam Deck (news)", "Valve Steam Deck", "gaming", "hardware-pc"),

        // ── Worldwide coverage (validated live against the shipped catalogue) ──
        // One feed per outlet: regional desks, vendor newsrooms and specialised press
        // across Arabic, German, Spanish, French, Italian, Portuguese, Russian, Chinese,
        // Japanese, Korean, Turkish and English-language markets.
        rss("engadget", "Engadget", "https://www.engadget.com", "https://www.engadget.com/rss.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "hardware-mobile"),
        rss("verge-main", "The Verge", "https://www.theverge.com", "https://www.theverge.com/rss/index.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products"),
        rss("wired", "WIRED", "https://www.wired.com", "https://www.wired.com/feed/rss", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "security-crypto"),
        rss("zdnet", "ZDNET", "https://www.zdnet.com", "https://www.zdnet.com/news/rss.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "cloud", "dev-tools"),
        rss("cnet", "CNET", "https://www.cnet.com", "https://www.cnet.com/rss/news/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "hardware-mobile"),
        rss("arstechnica-gadgets", "Ars Technica Gadgets", "https://feeds.arstechnica.com", "https://feeds.arstechnica.com/arstechnica/gadgets", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products"),
        rss("register-software", "The Register Software", "https://www.theregister.com", "https://www.theregister.com/software/headlines.atom", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "dev-tools", "cloud"),
        rss("techradar", "TechRadar", "https://www.techradar.com", "https://www.techradar.com/feeds.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "hardware-mobile"),
        rss("digitaltrends", "Digital Trends", "https://www.digitaltrends.com", "https://www.digitaltrends.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products"),
        rss("techspot", "TechSpot", "https://www.techspot.com", "https://www.techspot.com/backend.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-pc"),
        rss("thenextweb", "The Next Web", "https://thenextweb.com", "https://thenextweb.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "ai-models"),
        rss("slashdot", "Slashdot", "https://rss.slashdot.org", "https://rss.slashdot.org/Slashdot/slashdotMain", SourceKind.COMMUNITY, Reliability.COMMUNITY, "en", "dev-tools", "oss-projects"),
        rss("restofworld", "Rest of World", "https://restofworld.org", "https://restofworld.org/feed/latest/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products"),
        rss("marktechpost", "MarkTechPost", "https://www.marktechpost.com", "https://www.marktechpost.com/feed/", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "ai-models", "ai-benchmark"),
        rss("thegradient", "The Gradient", "https://thegradient.pub", "https://thegradient.pub/rss/", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "ai-models", "ai-reasoning"),
        rss("importai", "Import AI", "https://importai.substack.com", "https://importai.substack.com/feed", SourceKind.COMMUNITY, Reliability.ESTABLISHED, "en", "ai-models", "ai-infra"),
        rss("bair", "Berkeley AI Research", "https://bair.berkeley.edu", "https://bair.berkeley.edu/blog/feed.xml", SourceKind.RESEARCH, Reliability.OFFICIAL, "en", "ai-models"),
        rss("mit-ai", "MIT News AI", "https://news.mit.edu", "https://news.mit.edu/rss/topic/artificial-intelligence2", SourceKind.RESEARCH, Reliability.OFFICIAL, "en", "ai-models"),
        rss("securityweek", "SecurityWeek", "https://www.securityweek.com", "https://www.securityweek.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-vulns", "security-breaches"),
        rss("darkreading", "Dark Reading", "https://www.darkreading.com", "https://www.darkreading.com/rss.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-breaches"),
        rss("schneier", "Schneier on Security", "https://www.schneier.com", "https://www.schneier.com/blog/atom.xml", SourceKind.COMMUNITY, Reliability.ESTABLISHED, "en", "security-crypto"),
        rss("malwarebytes", "Malwarebytes Labs", "https://www.malwarebytes.com", "https://www.malwarebytes.com/blog/feed/index.xml", SourceKind.RESEARCH, Reliability.ESTABLISHED, "en", "security-tools", "security-breaches"),
        rss("cyberscoop", "CyberScoop", "https://cyberscoop.com", "https://cyberscoop.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-breaches"),
        rss("gbhackers", "GBHackers", "https://gbhackers.com", "https://gbhackers.com/feed/", SourceKind.NEWS, Reliability.COMMUNITY, "en", "security-vulns"),
        rss("hackread", "Hackread", "https://www.hackread.com", "https://www.hackread.com/feed/", SourceKind.NEWS, Reliability.COMMUNITY, "en", "security-breaches"),
        rss("security-affairs", "Security Affairs", "https://securityaffairs.com", "https://securityaffairs.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "security-vulns"),
        rss("extremetech", "ExtremeTech", "https://www.extremetech.com", "https://www.extremetech.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "hardware-cpu"),
        rss("computerbase", "ComputerBase", "https://www.computerbase.de", "https://www.computerbase.de/rss/news.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "de", "hardware-pc", "hardware-gpu"),
        rss("9to5google", "9to5Google", "https://9to5google.com", "https://9to5google.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-android", "hardware-mobile"),
        rss("macrumors", "MacRumors", "https://www.macrumors.com", "https://www.macrumors.com/macrumors.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-apple", "hardware-mobile"),
        rss("androidpolice", "Android Police", "https://www.androidpolice.com", "https://www.androidpolice.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-android"),
        rss("windowscentral", "Windows Central", "https://www.windowscentral.com", "https://www.windowscentral.com/feeds/news", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-windows"),
        rss("neowin", "Neowin", "https://www.neowin.net", "https://www.neowin.net/news/rss/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-windows", "products"),
        rss("imore", "iMore", "https://www.imore.com", "https://www.imore.com/feeds.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "os-apple"),
        rss("ign", "IGN", "https://feeds.ign.com", "https://feeds.ign.com/ign/all", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),
        rss("gamespot", "GameSpot", "https://www.gamespot.com", "https://www.gamespot.com/feeds/mashup/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),
        rss("pcgamesn", "PCGamesN", "https://www.pcgamesn.com", "https://www.pcgamesn.com/mainrss.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),
        rss("vg247", "VG247", "https://www.vg247.com", "https://www.vg247.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),
        rss("polygon", "Polygon", "https://www.polygon.com", "https://www.polygon.com/rss/index.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),
        rss("nintendolife", "Nintendo Life", "https://www.nintendolife.com", "https://www.nintendolife.com/feeds/latest", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),
        rss("pushsquare", "Push Square", "https://www.pushsquare.com", "https://www.pushsquare.com/feeds/latest", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "gaming"),
        rss("space", "Space.com", "https://www.space.com", "https://www.space.com/feeds/news", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "science"),
        rss("sciencealert", "ScienceAlert", "https://www.sciencealert.com", "https://www.sciencealert.com/rss", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "science"),
        rss("newscientist", "New Scientist", "https://www.newscientist.com", "https://www.newscientist.com/feed/home/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "science"),
        rss("nature", "Nature", "https://www.nature.com", "https://www.nature.com/nature.rss", SourceKind.RESEARCH, Reliability.OFFICIAL, "en", "science"),
        rss("sciencenews", "Science News", "https://www.sciencenews.org", "https://www.sciencenews.org/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "science"),
        rss("electrek", "Electrek", "https://electrek.co", "https://electrek.co/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "hardware-iot"),
        rss("insideevs", "InsideEVs", "https://insideevs.com", "https://insideevs.com/rss/articles/all/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products"),
        rss("infoq", "InfoQ", "https://feed.infoq.com", "https://feed.infoq.com/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "dev-tools", "cloud"),
        rss("devclass", "DevClass", "https://devclass.com", "https://devclass.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "dev-tools"),
        rss("thenewstack", "The New Stack", "https://thenewstack.io", "https://thenewstack.io/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "cloud", "dev-tools"),
        rss("golem", "Golem", "https://www.golem.de", "https://www.golem.de/rss.php?feed=RSS2.0", SourceKind.NEWS, Reliability.ESTABLISHED, "de", "products", "security-vulns"),
        rss("t3n", "t3n", "https://t3n.de", "https://t3n.de/rss.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "de", "products", "dev-tools"),
        rss("stadt-bremerhaven", "Caschys Blog", "https://stadt-bremerhaven.de", "https://stadt-bremerhaven.de/feed/", SourceKind.COMMUNITY, Reliability.COMMUNITY, "de", "products"),
        rss("xataka-movil", "Xataka Móvil", "https://www.xatakamovil.com", "https://www.xatakamovil.com/feedburner.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "es", "hardware-mobile"),
        rss("hipertextual", "Hipertextual", "https://hipertextual.com", "https://hipertextual.com/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "es", "products"),
        rss("numerama", "Numerama", "https://www.numerama.com", "https://www.numerama.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "fr", "products"),
        rss("journaldugeek", "Journal du Geek", "https://www.journaldugeek.com", "https://www.journaldugeek.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "fr", "products"),
        rss("01net", "01net", "https://www.01net.com", "https://www.01net.com/rss/info/flux-rss/flux-toutes-les-actualites/", SourceKind.NEWS, Reliability.ESTABLISHED, "fr", "products", "security-vulns"),
        rss("hdblog", "HDBlog", "https://www.hdblog.it", "https://www.hdblog.it/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "it", "hardware-mobile"),
        rss("olhardigital", "Olhar Digital", "https://olhardigital.com.br", "https://olhardigital.com.br/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "pt", "products"),
        rss("canaltech", "Canaltech", "https://canaltech.com.br", "https://canaltech.com.br/rss/", SourceKind.NEWS, Reliability.ESTABLISHED, "pt", "products"),
        rss("ixbt", "iXBT", "https://www.ixbt.com", "https://www.ixbt.com/export/news.rss", SourceKind.NEWS, Reliability.ESTABLISHED, "ru", "hardware-pc"),
        rss("3dnews", "3DNews", "https://3dnews.ru", "https://3dnews.ru/news/rss/", SourceKind.NEWS, Reliability.ESTABLISHED, "ru", "hardware-pc"),
        rss("habr", "Habr", "https://habr.com", "https://habr.com/ru/rss/news/?fl=ru", SourceKind.COMMUNITY, Reliability.COMMUNITY, "ru", "dev-tools"),
        rss("ithome", "IT之家", "https://www.ithome.com", "https://www.ithome.com/rss/", SourceKind.NEWS, Reliability.ESTABLISHED, "zh", "products"),
        rss("cnbeta", "cnBeta", "https://www.cnbeta.com.tw", "https://www.cnbeta.com.tw/backend.php", SourceKind.NEWS, Reliability.COMMUNITY, "zh", "products"),
        rss("gigazine", "GIGAZINE", "https://gigazine.net", "https://gigazine.net/news/rss_2.0/", SourceKind.NEWS, Reliability.COMMUNITY, "ja", "products"),
        rss("itmedia", "ITmedia", "https://rss.itmedia.co.jp", "https://rss.itmedia.co.jp/rss/2.0/news_bursts.xml", SourceKind.NEWS, Reliability.ESTABLISHED, "ja", "products"),
        rss("webrazzi", "Webrazzi", "https://webrazzi.com", "https://webrazzi.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "tr", "products"),
        rss("shiftdelete", "ShiftDelete", "https://shiftdelete.net", "https://shiftdelete.net/feed", SourceKind.NEWS, Reliability.ESTABLISHED, "tr", "products"),
        rss("arabhardware", "عرب هاردوير", "https://www.arabhardware.net", "https://www.arabhardware.net/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "ar", "hardware-pc"),
        rss("gadgets360", "Gadgets 360", "https://feeds.feedburner.com", "https://feeds.feedburner.com/gadgets360-latest", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products", "hardware-mobile"),
        rss("toi-tech", "TOI Tech", "https://timesofindia.indiatimes.com", "https://timesofindia.indiatimes.com/rssfeeds/66949542.cms", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products"),
        rss("techcabal", "TechCabal", "https://techcabal.com", "https://techcabal.com/feed/", SourceKind.NEWS, Reliability.ESTABLISHED, "en", "products"),
        rss("samsung-newsroom", "Samsung Newsroom", "https://news.samsung.com", "https://news.samsung.com/global/feed", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "hardware-mobile", "products"),
        rss("raspberrypi", "Raspberry Pi", "https://www.raspberrypi.com", "https://www.raspberrypi.com/news/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "hardware-iot", "dev-tools"),
        rss("arduino", "Arduino Blog", "https://blog.arduino.cc", "https://blog.arduino.cc/feed/", SourceKind.OFFICIAL, Reliability.OFFICIAL, "en", "hardware-iot"),

        // ── Community & discovery engines ────────────────────────────────────
        Source(
            id = "hacker-news",
            name = "Hacker News",
            homepage = "https://news.ycombinator.com",
            engine = SourceEngine.HACKER_NEWS,
            endpoint = "https://hacker-news.firebaseio.com/v0",
            kind = SourceKind.COMMUNITY,
            reliability = Reliability.COMMUNITY,
            language = "en",
            topics = listOf("dev-tools", "oss-projects", "products"),
        ),
        Source(
            id = "github-trending",
            name = "GitHub Rising",
            homepage = "https://github.com/trending",
            engine = SourceEngine.GITHUB_SEARCH,
            endpoint = "stars:>50 pushed:>now-7d",
            kind = SourceKind.REPOSITORY,
            reliability = Reliability.ESTABLISHED,
            language = "en",
            topics = listOf("oss-projects", "dev-tools"),
        ),
        Source(
            id = "gitlab-trending",
            name = "GitLab New Projects",
            homepage = "https://gitlab.com/explore/projects",
            engine = SourceEngine.GITLAB_SEARCH,
            endpoint = "https://gitlab.com/api/v4/projects",
            kind = SourceKind.REPOSITORY,
            reliability = Reliability.ESTABLISHED,
            language = "en",
            topics = listOf("oss-projects", "dev-tools"),
            notes = "Codeberg refuses unauthenticated search, so it is not polled.",
        ),
        Source(
            id = "nvd",
            name = "NVD / NIST",
            homepage = "https://nvd.nist.gov",
            engine = SourceEngine.NVD,
            endpoint = "https://services.nvd.nist.gov/rest/json/cves/2.0",
            kind = SourceKind.SECURITY_DB,
            reliability = Reliability.OFFICIAL,
            language = "en",
            topics = listOf("security-vulns"),
        ),
        Source(
            id = "cisa-kev",
            name = "CISA KEV",
            homepage = "https://www.cisa.gov/known-exploited-vulnerabilities-catalog",
            engine = SourceEngine.CISA_KEV,
            endpoint = "https://www.cisa.gov/sites/default/files/feeds/known_exploited_vulnerabilities.json",
            kind = SourceKind.SECURITY_DB,
            reliability = Reliability.OFFICIAL,
            language = "en",
            topics = listOf("security-vulns", "security-breaches"),
        ),
    )

    val byId: Map<String, Source> = all.associateBy { it.id }
}
