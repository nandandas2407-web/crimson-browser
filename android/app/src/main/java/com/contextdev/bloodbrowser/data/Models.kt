package com.contextdev.bloodbrowser.data

enum class EngineMode(val id: String, val label: String) {
    BLOOD("blood", "Blood"),
    WEBVIEW("webview", "WebView");

    companion object {
        fun fromId(id: String?): EngineMode = if (id == WEBVIEW.id) WEBVIEW else BLOOD
    }
}

enum class SearchEngine(val id: String, val label: String, val urlTemplate: String) {
    DUCKDUCKGO("ddg", "DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    GOOGLE("google", "Google", "https://www.google.com/search?q=%s"),
    BRAVE("brave", "Brave", "https://search.brave.com/search?q=%s"),
    BING("bing", "Bing", "https://www.bing.com/search?q=%s"),
    WIKIPEDIA("wiki", "Wikipedia", "https://en.wikipedia.org/wiki/Special:Search?search=%s");

    companion object {
        fun fromId(id: String?): SearchEngine = entries.firstOrNull { it.id == id } ?: DUCKDUCKGO
    }
}

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class ToolbarPosition(val id: String, val label: String) {
    TOP("top", "Top"),
    BOTTOM("bottom", "Bottom");

    companion object {
        fun fromId(id: String?): ToolbarPosition = if (id == BOTTOM.id) BOTTOM else TOP
    }
}

data class BrowserTab(
    val id: String,
    var url: String = "",
    var title: String = "New tab",
    var isPrivate: Boolean = false,
    var isDesktop: Boolean = false,
    var engine: EngineMode = EngineMode.BLOOD,
    var groupName: String = "",
    var lastVisited: Long = System.currentTimeMillis(),
    var canGoBack: Boolean = false,
    var canGoForward: Boolean = false,
    var progress: Int = 0,
    var isLoading: Boolean = false,
    var blockedCount: Int = 0,
    var thumbnailPath: String? = null,
    @Volatile var currentPageHost: String = ""
) {
    val isNewTab: Boolean get() = url.isBlank() || url == "blood://newtab"
}

data class Bookmark(
    val id: Long = 0,
    val title: String,
    val url: String,
    val folder: String = "General",
    val isReadingList: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class HistoryEntry(
    val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

data class DownloadEntry(
    val id: Long = 0,
    val fileName: String,
    val url: String,
    val filePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val status: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class SpeedDialItem(
    val id: Long = 0,
    val title: String,
    val url: String,
    val colorHex: Int
)

data class PageSuggestion(
    val title: String,
    val url: String,
    val isBookmark: Boolean = false,
    val isSearch: Boolean = false
)
