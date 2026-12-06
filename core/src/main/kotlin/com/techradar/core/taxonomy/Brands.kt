package com.techradar.core.taxonomy

/**
 * Companies and labs the engine can recognise in coverage. This is deliberately data, not
 * an enum: the classifier tags anything it finds here, and the app turns those tags into
 * company rows the reader can follow. A company that never appears costs nothing; a new
 * one is added by appending a line, and [com.techradar.core.classify.Classifier] picks it
 * up immediately.
 */
object Brands {

    /** id (lowercase, matching form) to display name. */
    private val labels: Map<String, String> = mapOf(
        // AI labs, model providers and developer platforms
        "openai" to "OpenAI",
        "anthropic" to "Anthropic",
        "google" to "Google",
        "deepmind" to "Google DeepMind",
        "meta" to "Meta",
        "microsoft" to "Microsoft",
        "nvidia" to "NVIDIA",
        "xai" to "xAI",
        "deepseek" to "DeepSeek",
        "mistral" to "Mistral AI",
        "alibaba" to "Alibaba",
        "qwen" to "Qwen",
        "hugging face" to "Hugging Face",
        "cohere" to "Cohere",
        "perplexity" to "Perplexity",
        "stability ai" to "Stability AI",
        "bytedance" to "ByteDance",
        "tencent" to "Tencent",
        "baidu" to "Baidu",
        "groq" to "Groq",
        "cerebras" to "Cerebras",
        "together ai" to "Together AI",
        "ollama" to "Ollama",
        "lm studio" to "LM Studio",
        "replit" to "Replit",
        "cursor" to "Cursor",
        "github" to "GitHub",
        "gitlab" to "GitLab",
        "ai21" to "AI21 Labs",
        "sambanova" to "SambaNova",
        "fireworks ai" to "Fireworks AI",
        // silicon and components
        "intel" to "Intel",
        "amd" to "AMD",
        "qualcomm" to "Qualcomm",
        "mediatek" to "MediaTek",
        "arm" to "Arm",
        "tsmc" to "TSMC",
        "asml" to "ASML",
        "samsung" to "Samsung",
        "sk hynix" to "SK hynix",
        "micron" to "Micron",
        "broadcom" to "Broadcom",
        "marvell" to "Marvell",
        "texas instruments" to "Texas Instruments",
        "analog devices" to "Analog Devices",
        "stmicroelectronics" to "STMicroelectronics",
        "infineon" to "Infineon",
        "kioxia" to "Kioxia",
        "toshiba" to "Toshiba",
        "sandisk" to "SanDisk",
        "synopsys" to "Synopsys",
        "cadence" to "Cadence",
        // systems and devices
        "apple" to "Apple",
        "lenovo" to "Lenovo",
        "dell" to "Dell",
        "hp" to "HP",
        "asus" to "ASUS",
        "acer" to "Acer",
        "msi" to "MSI",
        "gigabyte" to "GIGABYTE",
        "asrock" to "ASRock",
        "framework" to "Framework",
        "system76" to "System76",
        "raspberry pi" to "Raspberry Pi",
        "arduino" to "Arduino",
        "espressif" to "Espressif",
        "xiaomi" to "Xiaomi",
        "oppo" to "OPPO",
        "vivo" to "vivo",
        "oneplus" to "OnePlus",
        "realme" to "realme",
        "honor" to "HONOR",
        "huawei" to "Huawei",
        "motorola" to "Motorola",
        "sony" to "Sony",
        "nokia" to "Nokia",
        "tcl" to "TCL",
        // printing and fabrication
        "epson" to "Epson",
        "canon" to "Canon",
        "brother" to "Brother",
        "xerox" to "Xerox",
        "ricoh" to "Ricoh",
        "kyocera" to "Kyocera",
        "prusa" to "Prusa",
        "bambu lab" to "Bambu Lab",
        "creality" to "Creality",
        "anycubic" to "Anycubic",
        "formlabs" to "Formlabs",
        "stratasys" to "Stratasys",
        // storage and networking
        "seagate" to "Seagate",
        "western digital" to "Western Digital",
        "synology" to "Synology",
        "qnap" to "QNAP",
        "netapp" to "NetApp",
        "pure storage" to "Pure Storage",
        "cisco" to "Cisco",
        "juniper" to "Juniper",
        "arista" to "Arista",
        "ubiquiti" to "Ubiquiti",
        "netgear" to "Netgear",
        "tp-link" to "TP-Link",
        "d-link" to "D-Link",
        "mikrotik" to "MikroTik",
        "ericsson" to "Ericsson",
        "zte" to "ZTE",
        // cloud and infrastructure
        "aws" to "AWS",
        "amazon" to "Amazon",
        "azure" to "Azure",
        "oracle" to "Oracle",
        "cloudflare" to "Cloudflare",
        "digitalocean" to "DigitalOcean",
        "hetzner" to "Hetzner",
        "ovhcloud" to "OVHcloud",
        "linode" to "Linode",
        "vultr" to "Vultr",
        "akamai" to "Akamai",
        "fastly" to "Fastly",
        "ibm" to "IBM",
        "scaleway" to "Scaleway",
        // operating-system vendors
        "canonical" to "Canonical",
        "red hat" to "Red Hat",
        "suse" to "SUSE",
        // gaming
        "nintendo" to "Nintendo",
        "valve" to "Valve",
        "epic games" to "Epic Games",
        "unity" to "Unity",
        "godot" to "Godot",
        "cd projekt" to "CD Projekt",
        "rockstar" to "Rockstar",
        "ubisoft" to "Ubisoft",
        "activision" to "Activision",
        "blizzard" to "Blizzard",
        "riot games" to "Riot Games",
        "fromsoftware" to "FromSoftware",
        // robotics, space and quantum
        "boston dynamics" to "Boston Dynamics",
        "tesla" to "Tesla",
        "spacex" to "SpaceX",
        "blue origin" to "Blue Origin",
        "rocket lab" to "Rocket Lab",
        "quantinuum" to "Quantinuum",
        "ionq" to "IonQ",
        "rigetti" to "Rigetti",
        "psiquantum" to "PsiQuantum",
        "d-wave" to "D-Wave",
    )

    /** Lowercase matching forms, used by the classifier to tag coverage. */
    val all: List<String> = labels.keys.toList()

    val known: Set<String> = labels.keys

    fun label(id: String): String? = labels[id]

    /** Filters tags down to company ids. */
    fun extract(tags: Iterable<String>): List<String> =
        tags.map { it.lowercase() }.filter { it in labels }.distinct()
}
