package com.techradar.core.taxonomy

import com.techradar.core.model.Topic

/**
 * Seed taxonomy. This is only a starting point: [com.techradar.core.discovery.TopicDiscovery]
 * proposes new topics from real coverage, and nothing in the app is keyed to a fixed enum,
 * so unknown domains flow through as discovered topics instead of being dropped.
 */
object SeedTopics {

    val all: List<Topic> = listOf(
        topic(
            "ai-models", "AI Models", "نماذج الذكاء الاصطناعي",
            "llm", "large language model", "foundation model", "multimodal", "transformer",
            "gpt", "claude", "gemini", "llama", "qwen", "deepseek", "mistral", "grok", "phi",
            "gemma", "model weights", "checkpoint", "context window", "mixture of experts",
        ),
        topic(
            "ai-agents", "AI Agents", "وكلاء الذكاء الاصطناعي",
            "agent", "ai agent", "ai agents", "agentic", "tool use", "mcp",
            "autonomous agent", "computer use", "multi-agent", "orchestration",
            "agent framework",
        ),
        topic(
            "ai-image-video", "Image & Video Models", "توليد الصور والفيديو",
            "midjourney", "stable diffusion", "sdxl", "flux", "image generation",
            "video generation", "sora", "veo", "runway", "text to image", "text to video",
        ),
        topic(
            "ai-audio", "Speech & Audio Models", "الصوت والكلام",
            "text to speech", "speech recognition", "whisper", "elevenlabs", "voice clone",
            "asr", "tts", "audio model", "music generation",
        ),
        topic(
            "ai-code", "Coding Models", "نماذج البرمجة",
            "copilot", "codex", "code generation", "coding model", "cursor", "aider",
            "swe-bench", "code completion", "vibe coding",
        ),
        topic(
            "ai-reasoning", "Reasoning Models", "الاستدلال",
            "reasoning model", "chain of thought", "o1", "o3", "o4", "r1", "thinking model",
            "arc-agi", "gpqa", "inference time compute",
        ),
        topic(
            "ai-local", "Local & Edge AI", "النماذج المحلية والأطراف",
            "local llm", "on-device ai", "edge ai", "ollama", "llama.cpp", "gguf",
            "quantization", "npu", "offline model", "small language model", "slm",
        ),
        topic(
            "ai-benchmark", "Benchmarks", "الاختبارات والمقارنات",
            "benchmark", "leaderboard", "mmlu", "lmarena", "elo", "evaluation",
            "state of the art", "sota", "score",
        ),
        topic(
            "ai-infra", "AI Infrastructure", "البنية التحتية للذكاء الاصطناعي",
            "gpu cloud", "inference", "vllm", "tensorrt", "cuda", "rocm", "vector database",
            "fine-tuning", "model hosting", "tpu", "serving", "quantization aware",
        ),
        topic(
            "hardware-cpu", "Processors", "المعالجات",
            "cpu", "intel", "amd", "qualcomm", "arm", "risc-v", "xeon", "ryzen",
            "core ultra", "snapdragon", "mediatek", "tsmc", "3nm", "2nm", "chiplet",
        ),
        topic(
            "hardware-gpu", "Graphics Cards", "بطاقات الرسوميات",
            "gpu", "nvidia", "geforce", "radeon", "arc", "rtx", "h100", "h200", "b200",
            "vram", "dlss", "fsr", "graphics card",
        ),
        topic(
            "hardware-pc", "PCs & Servers", "الحواسيب والخوادم",
            "laptop", "desktop", "workstation", "mini pc", "motherboard", "bios", "uefi",
            "psu", "cooling", "ultrabook", "server", "sbc", "gaming pc",
        ),
        topic(
            "hardware-mobile", "Phones & Tablets", "الهواتف والأجهزة اللوحية",
            "smartphone", "iphone", "galaxy", "pixel", "foldable", "tablet", "smartwatch",
            "wearable", "modem", "battery", "camera", "display",
        ),
        topic(
            "hardware-xr", "VR & AR", "الواقع الافتراضي والمعزز",
            "vr", "ar", "xr", "headset", "quest", "vision pro", "mixed reality", "spatial computing",
        ),
        topic(
            "hardware-printer", "Printers & Imaging", "الطابعات والتصوير",
            "printer", "laser printer", "inkjet", "3d printer", "toner", "scanner", "photocopier",
        ),
        topic(
            "hardware-storage", "Storage & Memory", "التخزين والذاكرة",
            "ssd", "nvme", "hdd", "ddr5", "lpddr", "hbm", "nas", "sd card", "usb flash",
            "pcie", "memory bandwidth",
        ),
        topic(
            "hardware-network", "Networking Hardware", "أجهزة الشبكات",
            "router", "switch", "wi-fi", "wifi 7", "ethernet", "5g", "6g", "fiber",
            "bluetooth", "uwb", "access point", "antenna", "satellite",
        ),
        topic(
            "hardware-display", "Displays", "الشاشات",
            "oled", "mini led", "microled", "monitor", "television", "hdr", "refresh rate",
            "qd-oled", "panel",
        ),
        topic(
            "hardware-iot", "IoT & Robotics", "إنترنت الأشياء والروبوتات",
            "iot", "raspberry pi", "esp32", "arduino", "microcontroller", "robotics",
            "drone", "humanoid", "smart home", "ros",
        ),
        topic(
            "security-vulns", "Vulnerabilities", "الثغرات الأمنية",
            "cve", "vulnerability", "zero-day", "0-day", "patch", "advisory", "cvss",
            "exploited", "security update", "remote code execution", "privilege escalation",
        ),
        topic(
            "security-breaches", "Breaches & Attacks", "الاختراقات والهجمات",
            "breach", "data leak", "ransomware", "malware", "phishing", "botnet", "apt",
            "supply chain attack", "hacked", "stolen", "cyberattack", "infostealer",
        ),
        topic(
            "security-crypto", "Cryptography & Protocols", "التشفير والبروتوكولات",
            "tls", "ssh", "dnssec", "quic", "cryptography", "encryption", "certificate",
            "post-quantum", "passkey", "webauthn", "vpn", "wireguard", "ipsec",
        ),
        topic(
            "security-tools", "Security Tooling", "أدوات الأمن",
            "bug bounty", "pentest", "fuzzing", "disclosure", "exploit", "forensics",
            "security tool", "red team", "blue team", "threat intelligence",
        ),
        topic(
            "os-linux", "Linux & Kernel", "لينكس والنواة",
            "linux", "kernel", "ubuntu", "debian", "fedora", "arch linux", "opensuse",
            "nixos", "distro", "wayland", "systemd", "gnome", "kde",
        ),
        topic(
            "os-windows", "Windows", "ويندوز",
            "windows", "windows 11", "microsoft", "directx", "winget", "ntfs",
        ),
        topic(
            "os-android", "Android", "أندرويد",
            "android", "aosp", "play store", "apk", "material you", "android update",
        ),
        topic(
            "os-apple", "Apple Platforms", "منصات آبل",
            "ios", "macos", "ipados", "watchos", "tvos", "apple silicon", "xcode", "swift",
        ),
        topic(
            "os-other", "Other Systems", "أنظمة تشغيل أخرى",
            "freebsd", "openbsd", "netbsd", "chromeos", "embedded os", "bootloader",
            "firmware", "hypervisor",
        ),
        topic(
            "oss-projects", "Open Source", "المشاريع مفتوحة المصدر",
            "github", "gitlab", "codeberg", "open source", "repository", "release",
            "license", "stars", "library", "framework", "pull request",
        ),
        topic(
            "dev-tools", "Developer Tools", "أدوات المطورين",
            "sdk", "api", "cli", "ide", "compiler", "database", "devops", "runtime",
            "programming language", "package manager",
        ),
        topic(
            "cloud", "Cloud & Data Centers", "الحوسبة السحابية",
            "aws", "azure", "google cloud", "kubernetes", "docker", "podman", "serverless",
            "container", "edge computing", "cloudflare", "vps", "data center", "oracle cloud",
        ),
        topic(
            "gaming", "Gaming", "الألعاب",
            "playstation", "xbox", "nintendo", "steam", "epic games", "unreal engine",
            "unity", "godot", "ray tracing", "esports", "game engine", "gog",
        ),
        topic(
            "protocols", "Internet & Protocols", "الإنترنت والبروتوكولات",
            "http/3", "quic", "dns", "bgp", "ipv6", "webrtc", "webgpu", "webassembly",
            "w3c", "ietf", "rfc", "tcp", "websocket", "http/2",
        ),
        topic(
            "apps", "Apps & Software", "التطبيقات والبرامج",
            "whatsapp", "telegram", "signal messenger", "discord", "slack", "notion",
            "figma", "spotify", "youtube", "google workspace", "microsoft 365",
            "chrome browser", "firefox", "opera browser", "vivaldi", "edge browser",
            "visual studio code", "vscode", "jetbrains", "obs studio", "vlc",
            "blender", "gimp", "krita", "dropbox", "nextcloud", "jellyfin", "immich",
            "app update", "desktop app", "mobile app", "release notes",
        ),
        topic(
            "products", "Products & Companies", "المنتجات والشركات",
            "launch", "announced", "release date", "startup", "funding", "acquisition",
            "pricing", "patent", "conference", "keynote", "roadmap",
        ),
        topic(
            "offers", "Free Offers", "العروض المجانية",
            "free tier", "free credits", "free trial", "giveaway", "discount", "coupon",
            "promo", "beta access", "hackathon", "scholarship", "free license",
        ),
        topic(
            "science", "Science & Emerging Tech", "العلوم والتقنيات الناشئة",
            "quantum computing", "photonics", "neuromorphic", "nanotechnology",
            "semiconductor", "fusion", "battery", "space", "brain-computer", "biotech",
            "autonomous vehicle", "advanced materials", "3d printing",
        ),
    )

    val general: Topic = Topic(
        id = "general",
        label = "General Tech",
        labelAr = "أخبار تقنية عامة",
        keywords = listOf("technology", "tech", "innovation"),
    )

    val byId: Map<String, Topic> = (all + general).associateBy { it.id }

    private fun topic(id: String, label: String, labelAr: String, vararg keywords: String) =
        Topic(id = id, label = label, labelAr = labelAr, keywords = keywords.toList())
}
