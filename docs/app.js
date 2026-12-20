(function () {
  "use strict";

  var INITIAL_VISIBLE = 3;

  var GALLERIES = {
    dark: [
      { src: "assets/screenshots/dark/1-record.png", alt: "One-Tap Recording — Dark Theme" },
      { src: "assets/screenshots/dark/2-video.png", alt: "Live Video & Zoom — Dark Theme" },
      { src: "assets/screenshots/dark/3-files.png", alt: "Organized by Date — Dark Theme" },
      { src: "assets/screenshots/dark/4-widget.png", alt: "Quick Floating Dial — Dark Theme" },
      { src: "assets/screenshots/dark/5-notification.png", alt: "Notification Controls — Dark Theme" }
    ],
    light: [
      { src: "assets/screenshots/light/1-record.png", alt: "Clean Light Theme — Audio Recorder" },
      { src: "assets/screenshots/light/2-video.png", alt: "Smooth Video Zoom — Light Theme" },
      { src: "assets/screenshots/light/3-files.png", alt: "Instant Playback — Light Theme" },
      { src: "assets/screenshots/light/4-widget.png", alt: "Floating Controls — Light Theme" },
      { src: "assets/screenshots/light/5-settings.png", alt: "Made Your Way — Light Theme" }
    ]
  };

  var root = document.documentElement;
  var metaTheme = document.getElementById("meta-theme-color");
  var siteThemeBtn = document.getElementById("site-theme-toggle");
  var siteThemeLabel = document.getElementById("site-theme-label");
  var heroImg = document.getElementById("hero-preview-img");
  var gridEl = document.getElementById("screenshot-grid");
  var galleryBtns = document.querySelectorAll("[data-gallery-theme]");
  var moreBtn = document.getElementById("gallery-more-btn");
  var moreLabel = document.getElementById("gallery-more-label");

  var lightbox = document.getElementById("lightbox");
  var lbImg = document.getElementById("lb-img");
  var lbClose = document.getElementById("lb-close");
  var lbPrev = document.getElementById("lb-prev");
  var lbNext = document.getElementById("lb-next");

  var activeGalleryTheme = root.getAttribute("data-theme") === "light" ? "light" : "dark";
  var galleryExpanded = false;
  var lightboxIndex = 0;

  function syncMoreButton(totalCount) {
    if (!moreBtn || !moreLabel) return;
    var extraCount = Math.max(0, totalCount - INITIAL_VISIBLE);
    if (extraCount === 0) {
      moreBtn.hidden = true;
      return;
    }
    moreBtn.hidden = false;
    moreBtn.setAttribute("aria-expanded", galleryExpanded ? "true" : "false");
    moreLabel.textContent = galleryExpanded
      ? "Show fewer"
      : "View more screens (+" + extraCount + ")";
  }

  function renderGallery(theme, animate) {
    activeGalleryTheme = theme === "light" ? "light" : "dark";
    galleryBtns.forEach(function (btn) {
      var isActive = btn.getAttribute("data-gallery-theme") === activeGalleryTheme;
      btn.classList.toggle("active", isActive);
      btn.setAttribute("aria-selected", isActive ? "true" : "false");
    });

    var items = GALLERIES[activeGalleryTheme];
    var visibleCount = galleryExpanded ? items.length : Math.min(INITIAL_VISIBLE, items.length);
    syncMoreButton(items.length);

    var updateCards = function () {
      gridEl.innerHTML = "";
      for (var idx = 0; idx < visibleCount; idx++) {
        (function (i) {
          var item = items[i];
          var card = document.createElement("button");
          card.type = "button";
          card.className = "shot-card";
          card.setAttribute("aria-label", "Preview " + item.alt);
          card.addEventListener("click", function () {
            openLightbox(i);
          });

          var img = document.createElement("img");
          img.src = item.src;
          img.alt = item.alt;
          img.loading = "lazy";
          card.appendChild(img);
          gridEl.appendChild(card);
        })(idx);
      }
      gridEl.classList.remove("is-switching");
    };

    if (animate) {
      gridEl.classList.add("is-switching");
      window.setTimeout(updateCards, 130);
    } else {
      updateCards();
    }
  }

  function applySiteTheme(theme, syncGallery) {
    var next = theme === "light" ? "light" : "dark";
    root.setAttribute("data-theme", next);
    if (metaTheme) {
      metaTheme.setAttribute("content", next === "light" ? "#F7F9FC" : "#070A11");
    }
    if (siteThemeLabel) {
      siteThemeLabel.textContent = next === "light" ? "Dark" : "Light";
    }
    if (heroImg) {
      heroImg.src = next === "light"
        ? "assets/screenshots/light/1-record.png"
        : "assets/screenshots/dark/1-record.png";
    }
    try {
      localStorage.setItem("bgav-site-theme", next);
    } catch (_) {}
    if (syncGallery) {
      renderGallery(next, true);
    }
  }

  function openLightbox(index) {
    var items = GALLERIES[activeGalleryTheme];
    lightboxIndex = (index + items.length) % items.length;
    lbImg.src = items[lightboxIndex].src;
    lbImg.alt = items[lightboxIndex].alt;
    lightbox.hidden = false;
    document.body.style.overflow = "hidden";
  }

  function closeLightbox() {
    lightbox.hidden = true;
    document.body.style.overflow = "";
  }

  if (siteThemeBtn) {
    siteThemeBtn.addEventListener("click", function () {
      var current = root.getAttribute("data-theme") === "light" ? "light" : "dark";
      applySiteTheme(current === "light" ? "dark" : "light", true);
    });
  }

  galleryBtns.forEach(function (btn) {
    btn.addEventListener("click", function () {
      var target = btn.getAttribute("data-gallery-theme");
      if (target && target !== activeGalleryTheme) {
        renderGallery(target, true);
      }
    });
  });

  if (moreBtn) {
    moreBtn.addEventListener("click", function () {
      galleryExpanded = !galleryExpanded;
      renderGallery(activeGalleryTheme, true);
    });
  }

  var copyFdroidBtn = document.getElementById("copy-fdroid-btn");
  if (copyFdroidBtn) {
    copyFdroidBtn.addEventListener("click", function () {
      var repoUrl = copyFdroidBtn.getAttribute("data-repo-url");
      if (!repoUrl) return;
      var showCopied = function () {
        var orig = "Copy Repo Link";
        copyFdroidBtn.textContent = "Copied!";
        window.setTimeout(function () {
          copyFdroidBtn.textContent = orig;
        }, 2000);
      };
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(repoUrl).then(showCopied).catch(function () {
          window.prompt("Copy F-Droid repo link:", repoUrl);
        });
      } else {
        window.prompt("Copy F-Droid repo link:", repoUrl);
      }
    });
  }

  if (lbClose) lbClose.addEventListener("click", closeLightbox);
  if (lbPrev) lbPrev.addEventListener("click", function () { openLightbox(lightboxIndex - 1); });
  if (lbNext) lbNext.addEventListener("click", function () { openLightbox(lightboxIndex + 1); });
  if (lightbox) {
    lightbox.addEventListener("click", function (e) {
      if (e.target === lightbox) closeLightbox();
    });
  }

  document.addEventListener("keydown", function (e) {
    if (!lightbox || lightbox.hidden) return;
    if (e.key === "Escape") closeLightbox();
    if (e.key === "ArrowLeft") openLightbox(lightboxIndex - 1);
    if (e.key === "ArrowRight") openLightbox(lightboxIndex + 1);
  });

  var initialTheme = root.getAttribute("data-theme") === "light" ? "light" : "dark";
  applySiteTheme(initialTheme, false);
  renderGallery(initialTheme, false);

  fetch("https://api.github.com/repos/jinsu-2005/BGAV-Background-Video-Audio-Recorder/releases/latest")
    .then(function (r) { return r.ok ? r.json() : null; })
    .then(function (rel) {
      if (!rel || !Array.isArray(rel.assets)) return;
      var apk = rel.assets.find(function (a) { return a.name && a.name.indexOf("github") !== -1 && a.name.endsWith(".apk"); })
        || rel.assets.find(function (a) { return a.name && a.name.endsWith(".apk"); });
      if (!apk || !apk.browser_download_url) return;

      document.querySelectorAll(".js-apk-link").forEach(function (el) {
        el.href = apk.browser_download_url;
      });
      var mb = apk.size ? (apk.size / (1024 * 1024)).toFixed(1) + " MB" : "4.3 MB";
      var tag = rel.tag_name || "v2.0";
      var metaEl = document.getElementById("download-meta");
      if (metaEl) {
        metaEl.textContent = "BGAV Rec " + tag + " \u2022 Android 10 or newer \u2022 " + mb + " \u2022 Free forever";
      }
    })
    .catch(function () {});
})();
