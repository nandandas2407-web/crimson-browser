(() => {
  "use strict";

  const REPO_API = "https://api.github.com/repos/nandandas2407-web/crimson-browser";

  /* ------------------------------------------------------------------------
     1. Header scroll elevation
     ------------------------------------------------------------------------ */
  const header = document.querySelector(".site-header");
  if (header) {
    const syncHeader = () => {
      header.classList.toggle("is-scrolled", window.scrollY > 12);
    };
    syncHeader();
    window.addEventListener("scroll", syncHeader, { passive: true });
  }

  /* ------------------------------------------------------------------------
     2. Two-state theme toggle (follows modern-web-guidance dark-mode-toggle)
     ------------------------------------------------------------------------ */
  const metaScheme = document.querySelector('meta[name="color-scheme"]');
  const themeBtn = document.getElementById("theme-toggle");
  const systemDark = window.matchMedia("(prefers-color-scheme: dark)");

  function getRenderedScheme() {
    if (metaScheme && (metaScheme.content === "light" || metaScheme.content === "dark")) {
      return metaScheme.content;
    }
    return systemDark.matches ? "dark" : "light";
  }

  function applyScheme(override) {
    if (!metaScheme) return;
    metaScheme.content = override === "light" || override === "dark" ? override : "light dark";
  }

  if (themeBtn && metaScheme) {
    themeBtn.addEventListener("click", () => {
      const target = getRenderedScheme() === "dark" ? "light" : "dark";
      const system = systemDark.matches ? "dark" : "light";
      try {
        if (target === system) {
          localStorage.removeItem("color-scheme");
          applyScheme(null);
        } else {
          localStorage.setItem("color-scheme", target);
          applyScheme(target);
        }
      } catch (_) {
        applyScheme(target === system ? null : target);
      }
    });

    window.addEventListener("storage", (event) => {
      if (event.key === "color-scheme") {
        applyScheme(event.newValue);
      }
    });
  }

  /* ------------------------------------------------------------------------
     3. Mobile menu drawer
     ------------------------------------------------------------------------ */
  const navToggle = document.getElementById("nav-toggle");
  const mobileMenu = document.getElementById("mobile-menu");

  if (navToggle && mobileMenu) {
    const closeMenu = () => {
      navToggle.setAttribute("aria-expanded", "false");
      navToggle.setAttribute("aria-label", "Open menu");
      mobileMenu.hidden = true;
    };

    navToggle.addEventListener("click", () => {
      const expanded = navToggle.getAttribute("aria-expanded") === "true";
      navToggle.setAttribute("aria-expanded", String(!expanded));
      navToggle.setAttribute("aria-label", expanded ? "Open menu" : "Close menu");
      mobileMenu.hidden = expanded;
    });

    mobileMenu.addEventListener("click", (event) => {
      if (event.target.closest("a")) closeMenu();
    });

    window.addEventListener("resize", () => {
      if (window.innerWidth > 780) closeMenu();
    });
  }

  /* ------------------------------------------------------------------------
     4. Live GitHub star count (gracefully hides if offline / rate-limited)
     ------------------------------------------------------------------------ */
  const starNodes = document.querySelectorAll("[data-gh-stars]");
  if (starNodes.length > 0 && "fetch" in window) {
    fetch(REPO_API, { headers: { Accept: "application/vnd.github+json" } })
      .then((res) => (res.ok ? res.json() : null))
      .then((data) => {
        if (!data || typeof data.stargazers_count !== "number") return;
        const n = data.stargazers_count;
        const formatted = n >= 1000 ? `${(n / 1000).toFixed(1).replace(/\.0$/, "")}k` : String(n);
        for (const el of starNodes) {
          el.textContent = formatted;
          el.hidden = false;
        }
      })
      .catch(() => {});
  }

  /* ------------------------------------------------------------------------
     5. Launch video chapter sync + lazy-load fallback
     ------------------------------------------------------------------------ */
  const video = document.getElementById("launch-video");
  const chapterBtns = Array.from(document.querySelectorAll(".chapter-btn"));

  if (video && chapterBtns.length > 0) {
    const stops = chapterBtns.map((btn) => Number(btn.dataset.seek) || 0);

    for (const btn of chapterBtns) {
      btn.addEventListener("click", () => {
        const sec = Number(btn.dataset.seek) || 0;
        if (video.preload === "none" && video.dataset.poster) {
          video.poster = video.dataset.poster;
          delete video.dataset.poster;
          video.preload = "metadata";
        }
        video.currentTime = sec;
        video.play().catch(() => {});
        chapterBtns.forEach((b) => b.classList.toggle("is-active", b === btn));
      });
    }

    video.addEventListener("timeupdate", () => {
      const t = video.currentTime;
      let activeIdx = 0;
      for (let i = 0; i < stops.length; i++) {
        if (t >= stops[i] - 0.15) activeIdx = i;
      }
      chapterBtns.forEach((b, i) => b.classList.toggle("is-active", i === activeIdx));
    });
  }

  // Fallback for browsers without native video loading="lazy"
  if (!Object.hasOwn(HTMLMediaElement.prototype, "loading") && "IntersectionObserver" in window) {
    const lazyMedia = document.querySelectorAll('video[loading="lazy"]');
    const observer = new IntersectionObserver(
      (entries, obs) => {
        for (const entry of entries) {
          if (!entry.isIntersecting) continue;
          const media = entry.target;
          if (media.dataset.poster) {
            media.poster = media.dataset.poster;
            delete media.dataset.poster;
          }
          if (media.dataset.preload) {
            media.preload = media.dataset.preload;
            delete media.dataset.preload;
          }
          obs.unobserve(media);
        }
      },
      { rootMargin: "240px 0px" }
    );
    for (const media of lazyMedia) {
      if (media.hasAttribute("poster")) {
        media.dataset.poster = media.getAttribute("poster");
        media.removeAttribute("poster");
      }
      if (media.hasAttribute("preload") && media.getAttribute("preload") !== "none") {
        media.dataset.preload = media.getAttribute("preload");
      }
      media.preload = "none";
      observer.observe(media);
    }
  }

  /* ------------------------------------------------------------------------
     6. Dual-engine comparison tabs
     ------------------------------------------------------------------------ */
  const engineTabs = Array.from(document.querySelectorAll("[data-engine]"));
  const panelNative = document.getElementById("panel-native");
  const panelWebview = document.getElementById("panel-webview");

  for (const tab of engineTabs) {
    tab.addEventListener("click", () => {
      const choice = tab.dataset.engine;
      for (const t of engineTabs) {
        t.setAttribute("aria-selected", String(t === tab));
      }
      if (panelNative) panelNative.hidden = choice !== "native";
      if (panelWebview) panelWebview.hidden = choice !== "webview";
    });
  }

  /* ------------------------------------------------------------------------
     7. MCP code tabs & copy-to-clipboard
     ------------------------------------------------------------------------ */
  const codeTabs = Array.from(document.querySelectorAll(".code-tab"));
  const snippetAdb = document.getElementById("snippet-adb");
  const snippetJson = document.getElementById("snippet-json");
  const copyBtn = document.getElementById("copy-code-btn");
  const copyLabel = document.getElementById("copy-code-label");
  let activeSnippet = "adb";

  for (const tab of codeTabs) {
    tab.addEventListener("click", () => {
      activeSnippet = tab.dataset.snippet || "adb";
      codeTabs.forEach((t) => {
        const active = t === tab;
        t.classList.toggle("is-active", active);
        t.setAttribute("aria-selected", String(active));
      });
      if (snippetAdb) snippetAdb.hidden = activeSnippet !== "adb";
      if (snippetJson) snippetJson.hidden = activeSnippet !== "json";
      if (copyLabel) copyLabel.textContent = "Copy";
    });
  }

  if (copyBtn && copyLabel) {
    copyBtn.addEventListener("click", async () => {
      const pre = activeSnippet === "json" ? snippetJson : snippetAdb;
      const text = pre ? pre.textContent.trim() : "";
      if (!text) return;
      try {
        await navigator.clipboard.writeText(text);
        copyLabel.textContent = "Copied";
        window.setTimeout(() => {
          copyLabel.textContent = "Copy";
        }, 1800);
      } catch (_) {
        copyLabel.textContent = "Select manually";
      }
    });
  }

  /* ------------------------------------------------------------------------
     8. Screenshot Lightbox (<dialog closedby="any"> + fallback)
     ------------------------------------------------------------------------ */
  const SHOTS = [
    {
      src: "assets/screens/tablet-workspace.webp",
      fallback: "assets/screens/tablet-workspace.jpg",
      title: "Tablet Workspace",
      desc: "Live horizontal tab strip, wide omnibox, privacy counters & shortcuts",
      alt: "Crimson Browser tablet workspace screenshot"
    },
    {
      src: "assets/screens/phone-home.webp",
      fallback: "assets/screens/phone-home.jpg",
      title: "Phone Start Page",
      desc: "Bottom pill omnibox, ruby branding & one-tap Burn button",
      alt: "Crimson Browser phone start page screenshot"
    },
    {
      src: "assets/screens/phone-menu.webp",
      fallback: "assets/screens/phone-menu.jpg",
      title: "Menu Sheet",
      desc: "Navigation controls, extensions, Reader Mode & Crimson Shield",
      alt: "Crimson Browser menu sheet screenshot"
    },
    {
      src: "assets/screens/phone-privacy.webp",
      fallback: "assets/screens/phone-privacy.jpg",
      title: "Crimson Shield",
      desc: "Tracker counts, HTTPS upgrades, FLAG_SECURE & Panic Burn",
      alt: "Crimson Browser privacy shield screenshot"
    },
    {
      src: "assets/screens/phone-reader.webp",
      fallback: "assets/screens/phone-reader.jpg",
      title: "Editorial Reader Mode",
      desc: "Reading time, word count & Light / Sepia / Midnight / OLED themes",
      alt: "Crimson Browser Reader Mode screenshot"
    },
    {
      src: "assets/screens/phone-404.webp",
      fallback: "assets/screens/phone-404.jpg",
      title: "Default 404 & Error Page",
      desc: "Retry, Open in WebView & expandable diagnostics",
      alt: "Crimson Browser default 404 error page screenshot"
    }
  ];

  const lightbox = document.getElementById("lightbox");
  const lbImg = document.getElementById("lightbox-img");
  const lbTitle = document.getElementById("lightbox-title");
  const lbDesc = document.getElementById("lightbox-desc");
  const lbClose = document.getElementById("lightbox-close");
  const lbPrev = document.getElementById("lightbox-prev");
  const lbNext = document.getElementById("lightbox-next");
  let currentShot = 0;

  function renderShot(index) {
    currentShot = (index + SHOTS.length) % SHOTS.length;
    const item = SHOTS[currentShot];
    if (lbImg) {
      lbImg.src = item.src;
      lbImg.alt = item.alt;
      lbImg.onerror = () => {
        lbImg.onerror = null;
        lbImg.src = item.fallback;
      };
    }
    if (lbTitle) lbTitle.textContent = item.title;
    if (lbDesc) lbDesc.textContent = item.desc;
  }

  if (lightbox) {
    document.querySelectorAll("[data-shot]").forEach((btn) => {
      btn.addEventListener("click", () => {
        renderShot(Number(btn.dataset.shot) || 0);
        if (typeof lightbox.showModal === "function") {
          lightbox.showModal();
        }
      });
    });

    if (lbClose) lbClose.addEventListener("click", () => lightbox.close());
    if (lbPrev) lbPrev.addEventListener("click", () => renderShot(currentShot - 1));
    if (lbNext) lbNext.addEventListener("click", () => renderShot(currentShot + 1));

    lightbox.addEventListener("keydown", (event) => {
      if (event.key === "ArrowLeft") renderShot(currentShot - 1);
      if (event.key === "ArrowRight") renderShot(currentShot + 1);
    });

    // Mandatory fallback for browsers without <dialog closedby="any">
    if (!("closedBy" in HTMLDialogElement.prototype)) {
      lightbox.addEventListener("click", (event) => {
        if (event.target !== lightbox) return;
        const rect = lightbox.getBoundingClientRect();
        const inside =
          rect.top <= event.clientY &&
          event.clientY <= rect.top + rect.height &&
          rect.left <= event.clientX &&
          event.clientX <= rect.left + rect.width;
        if (!inside) lightbox.close();
      });
    }
  }

  /* ------------------------------------------------------------------------
     9. FAQ Expand / Collapse All toggle
     ------------------------------------------------------------------------ */
  const faqAccordion = document.getElementById("faq-accordion");
  const faqToggleAll = document.getElementById("faq-toggle-all");

  if (faqAccordion && faqToggleAll) {
    const getItems = () => Array.from(faqAccordion.querySelectorAll(":scope > details"));

    const syncFaqButton = () => {
      const allOpen = getItems().every((d) => d.open);
      faqToggleAll.setAttribute("aria-expanded", String(allOpen));
      faqToggleAll.textContent = allOpen ? "Collapse all" : "Expand all";
    };

    faqToggleAll.addEventListener("click", () => {
      const shouldOpen = faqToggleAll.getAttribute("aria-expanded") !== "true";
      for (const item of getItems()) item.open = shouldOpen;
      syncFaqButton();
    });

    faqAccordion.addEventListener("toggle", syncFaqButton, { capture: true });
  }
})();

/* ==========================================================================
   Live Release Downloads, SHA-256 Copy, Real GitHub Reviews, Share & Sticky Bar
   ========================================================================== */
(() => {
  "use strict";

  const RELEASES_API =
    "https://api.github.com/repos/nandandas2407-web/crimson-browser/releases/tags/v1.0.1";
  const REVIEWS_API =
    "https://api.github.com/repos/nandandas2407-web/crimson-browser/issues?labels=review&state=all&per_page=6";

  // 1. Live release download count (real GitHub Release counter)
  const dlNodes = document.querySelectorAll("[data-gh-downloads]");
  if (dlNodes.length > 0 && "fetch" in window) {
    fetch(RELEASES_API, { headers: { Accept: "application/vnd.github+json" } })
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (!data || !Array.isArray(data.assets)) return;
        const total = data.assets.reduce((acc, a) => acc + (a.download_count || 0), 0);
        if (total < 1) return;
        const label = total === 1 ? "1 download" : `${total.toLocaleString()} downloads`;
        for (const el of dlNodes) {
          el.textContent = label;
          el.hidden = false;
        }
      })
      .catch(() => {});
  }

  // 2. Copy APK SHA-256 checksum
  const copyShaBtn = document.getElementById("copy-sha-btn");
  const shaEl = document.getElementById("apk-sha256");
  if (copyShaBtn && shaEl) {
    copyShaBtn.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(shaEl.textContent.trim());
        copyShaBtn.textContent = "Copied";
        window.setTimeout(() => {
          copyShaBtn.textContent = "Copy checksum";
        }, 1800);
      } catch (_) {
        copyShaBtn.textContent = "Select text";
      }
    });
  }

  // 3. Load real public reviews submitted via GitHub Issue Form (label: review)
  const feed = document.getElementById("reviews-feed");
  function parseField(body, heading) {
    const re = new RegExp(`###\\s*${heading}\\s*\\n+([^#]+)`, "i");
    const m = (body || "").match(re);
    if (!m) return "";
    const val = m[1].trim();
    return val === "_No response_" ? "" : val;
  }

  function escapeText(str) {
    const div = document.createElement("div");
    div.textContent = str;
    return div.textContent;
  }

  if (feed && "fetch" in window) {
    fetch(REVIEWS_API, { headers: { Accept: "application/vnd.github+json" } })
      .then((r) => (r.ok ? r.json() : null))
      .then((issues) => {
        if (!Array.isArray(issues) || issues.length === 0) return;
        const valid = issues.filter((it) => !it.pull_request && (it.body || "").trim().length > 0);
        if (valid.length === 0) return;

        const frag = document.createDocumentFragment();
        for (const item of valid) {
          const ratingRaw = parseField(item.body, "Star rating");
          const stars = ratingRaw.match(/★+/);
          const device = parseField(item.body, "Device & Android version");
          const summary = parseField(item.body, "Your review") || item.body.slice(0, 260);
          const consent = /\[[xX]\]\s*It's okay to feature/.test(item.body || "");
          if (!consent) continue;

          const card = document.createElement("article");
          card.className = "review-card";

          const head = document.createElement("div");
          head.className = "review-card-head";
          const starEl = document.createElement("span");
          starEl.className = "review-stars";
          starEl.textContent = stars ? stars[0] : "★";
          head.appendChild(starEl);
          if (device) {
            const devEl = document.createElement("span");
            devEl.className = "review-device";
            devEl.textContent = escapeText(device.slice(0, 40));
            head.appendChild(devEl);
          }

          const bodyEl = document.createElement("p");
          bodyEl.className = "review-text";
          bodyEl.textContent = escapeText(summary.slice(0, 320));

          const authorEl = document.createElement("div");
          authorEl.className = "review-author";
          const link = document.createElement("a");
          link.href = item.html_url;
          link.target = "_blank";
          link.rel = "noopener noreferrer";
          const user = item.user && item.user.login ? `@${item.user.login}` : "GitHub user";
          link.textContent = `${user} · Read on GitHub →`;
          authorEl.appendChild(link);

          card.appendChild(head);
          card.appendChild(bodyEl);
          card.appendChild(authorEl);
          frag.appendChild(card);
        }

        if (frag.childNodes.length > 0) {
          feed.innerHTML = "";
          feed.appendChild(frag);
        }
      })
      .catch(() => {});
  }

  // 4. Share bar (native Web Share API + copy link)
  const nativeShareBtn = document.getElementById("native-share-btn");
  if (nativeShareBtn && typeof navigator.share === "function") {
    nativeShareBtn.hidden = false;
    nativeShareBtn.addEventListener("click", () => {
      navigator
        .share({
          title: "Crimson Browser — Fast, Private Android Browser",
          text: "Free, open-source dual-engine browser for Android phones & tablets with ad blocking, Reader Mode, extensions & local MCP.",
          url: "https://crimson-browser.netlify.app/"
        })
        .catch(() => {});
    });
  }

  const copySiteBtn = document.getElementById("copy-site-link-btn");
  if (copySiteBtn) {
    copySiteBtn.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText("https://crimson-browser.netlify.app/");
        copySiteBtn.textContent = "Link copied";
        window.setTimeout(() => {
          copySiteBtn.textContent = "Copy link";
        }, 1800);
      } catch (_) {
        copySiteBtn.textContent = "Copy URL";
      }
    });
  }

  // 5. Dismissible sticky mobile download bar after scrolling past hero
  const stickyCta = document.getElementById("sticky-cta");
  const stickyDismiss = document.getElementById("sticky-dismiss");
  let dismissed = false;
  if (stickyCta) {
    const syncSticky = () => {
      if (dismissed || window.innerWidth > 780) {
        stickyCta.hidden = true;
        return;
      }
      stickyCta.hidden = window.scrollY < 460;
    };
    syncSticky();
    window.addEventListener("scroll", syncSticky, { passive: true });
    window.addEventListener("resize", syncSticky);
    if (stickyDismiss) {
      stickyDismiss.addEventListener("click", () => {
        dismissed = true;
        stickyCta.hidden = true;
      });
    }
  }
})();
