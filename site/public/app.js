(() => {
  // Mobile Navigation Toggle
  const menuBtn = document.getElementById("mobileMenuBtn");
  const drawer = document.getElementById("mobileDrawer");
  if (menuBtn && drawer) {
    menuBtn.addEventListener("click", () => {
      const open = drawer.hidden;
      drawer.hidden = !open;
      menuBtn.setAttribute("aria-expanded", String(open));
    });
    drawer.querySelectorAll("a").forEach((a) =>
      a.addEventListener("click", () => {
        drawer.hidden = true;
        menuBtn.setAttribute("aria-expanded", "false");
      }),
    );
  }

  // ---- Interactive Dual-Posture Simulator ----
  const stage = document.getElementById("deviceStage");
  const hingeLabel = document.getElementById("hingeLabel");
  const radialOverlay = document.getElementById("radialOverlay");
  const radialSvg = document.getElementById("radialSvg");
  const foldedIme = document.getElementById("foldedIme");
  const foldedKeysEl = document.getElementById("foldedKeys");
  const mockEditor = document.getElementById("mockEditor");
  const gestureHud = document.getElementById("gestureHud");
  const heightSlider = document.getElementById("thumbHeightSlider");
  const heightVal = document.getElementById("thumbHeightVal");
  const heightWrap = document.getElementById("heightSliderWrap");
  const passBtn = document.getElementById("passThroughBtn");
  const passCountEl = document.getElementById("passCount");

  let posture = "unfolded";
  let layer = "ALPHA";
  let shifted = false;
  let thumbHeightPct = 56;
  let passCount = 0;
  let docText = "Flux Key hugs the edges while your content stays wide open.\nTry tapping keys or ✦L / R✦ -> ";
  let hudTimer = null;

  const LAYERS = {
    ALPHA: {
      left: [
        [
          ["z", "*"], ["x", "\""], ["c", "'"], ["v", ":"], ["b", ";"],
        ],
        [
          ["a", "@"], ["s", "#"], ["d", "$"], ["f", "_"], ["g", "&"],
        ],
        [
          ["q", "1"], ["w", "2"], ["e", "3"], ["r", "4"], ["t", "5"],
        ],
      ],
      right: [
        [
          ["n", "!"], ["m", "?"], [",", ";"], [".", ":"], ["?", "!"],
        ],
        [
          ["h", "-"], ["j", "+"], ["k", "("], ["l", ")"], ["'", "\""],
        ],
        [
          ["y", "6"], ["u", "7"], ["i", "8"], ["o", "9"], ["p", "0"],
        ],
      ],
      lCluster: [
        { lbl: "⇧", act: "SHIFT" },
        { lbl: "123", act: "SYM1" },
        { lbl: "🌐", act: "GLOBE" },
        { lbl: "␣", act: "SPACE" },
      ],
      rCluster: [
        { lbl: "␣", act: "SPACE" },
        { lbl: "⌫", act: "BKSP" },
        { lbl: "↵", act: "ENTER" },
      ],
    },
    SYM1: {
      left: [
        [["!", "¡"], ["?", "¿"], ["-", "—"], ["+", "±"], ["=", "≠"]],
        [["@", ""], ["#", ""], ["$", "€"], ["%", ""], ["&", ""]],
        [["1", "!"], ["2", "@"], ["3", "#"], ["4", "$"], ["5", "%"]],
      ],
      right: [
        [["*", "×"], ["\"", ""], ["'", "`"], ["_", "-"], [".", ","]],
        [["(", "["], [")", "]"], [":", ""], [";", ""], ["/", "\\"]],
        [["6", "^"], ["7", "&"], ["8", "*"], ["9", "("], ["0", ")"]],
      ],
      lCluster: [
        { lbl: "ABC", act: "ALPHA" },
        { lbl: "=\\<", act: "SYM2" },
        { lbl: "🌐", act: "GLOBE" },
        { lbl: "␣", act: "SPACE" },
      ],
      rCluster: [
        { lbl: "␣", act: "SPACE" },
        { lbl: "⌫", act: "BKSP" },
        { lbl: "↵", act: "ENTER" },
      ],
    },
    SYM2: {
      left: [
        [[">", "≥"], ["€", ""], ["£", ""], ["¥", ""], ["°", ""]],
        [["[", ""], ["]", ""], ["{", ""], ["}", ""], ["<", "≤"]],
        [["~", ""], ["`", ""], ["|", ""], ["^", ""], ["\\", ""]],
      ],
      right: [
        [["≤", ""], ["≥", ""], ["©", ""], ["™", ""], ["§", ""]],
        [["↓", ""], ["±", ""], ["×", ""], ["÷", ""], ["≠", ""]],
        [["•", ""], ["…", ""], ["←", ""], ["→", ""], ["↑", ""]],
      ],
      lCluster: [
        { lbl: "ABC", act: "ALPHA" },
        { lbl: "123", act: "SYM1" },
        { lbl: "🌐", act: "GLOBE" },
        { lbl: "␣", act: "SPACE" },
      ],
      rCluster: [
        { lbl: "␣", act: "SPACE" },
        { lbl: "⌫", act: "BKSP" },
        { lbl: "↵", act: "ENTER" },
      ],
    },
  };

  function showHud(msg) {
    if (!gestureHud) return;
    gestureHud.textContent = msg;
    gestureHud.hidden = false;
    clearTimeout(hudTimer);
    hudTimer = setTimeout(() => {
      gestureHud.hidden = true;
    }, 1700);
  }

  function renderDoc() {
    if (!mockEditor) return;
    mockEditor.textContent = "";
    mockEditor.appendChild(document.createTextNode(docText));
    const cur = document.createElement("span");
    cur.className = "mock-cursor";
    mockEditor.appendChild(cur);
  }

  function handleKeyInput(ch, act) {
    if (act === "SHIFT") {
      shifted = !shifted;
      renderKeyboards();
      return;
    }
    if (act === "SYM1") {
      layer = "SYM1";
      renderKeyboards();
      return;
    }
    if (act === "SYM2") {
      layer = "SYM2";
      renderKeyboards();
      return;
    }
    if (act === "ALPHA") {
      layer = "ALPHA";
      renderKeyboards();
      return;
    }
    if (act === "GLOBE") {
      showHud("🌐 Switched Input Method (Android IME Picker)");
      return;
    }
    if (act === "SPACE") {
      docText += " ";
      renderDoc();
      return;
    }
    if (act === "BKSP") {
      docText = docText.slice(0, -1);
      renderDoc();
      return;
    }
    if (act === "ENTER") {
      docText += "\n";
      renderDoc();
      return;
    }
    if (ch) {
      docText += shifted && layer === "ALPHA" ? ch.toUpperCase() : ch;
      if (shifted) {
        shifted = false;
        renderKeyboards();
      }
      renderDoc();
    }
  }

  function polar(cx, cy, r, deg) {
    const rad = (deg * Math.PI) / 180;
    return [cx + r * Math.cos(rad), cy + r * Math.sin(rad)];
  }

  function arcSectorPath(cx, cy, rIn, rOut, a1, a2) {
    const [x1, y1] = polar(cx, cy, rOut, a1);
    const [x2, y2] = polar(cx, cy, rOut, a2);
    const [x3, y3] = polar(cx, cy, rIn, a2);
    const [x4, y4] = polar(cx, cy, rIn, a1);
    const large = Math.abs(a2 - a1) > 180 ? 1 : 0;
    return `M ${x1.toFixed(1)} ${y1.toFixed(1)} A ${rOut} ${rOut} 0 ${large} 1 ${x2.toFixed(1)} ${y2.toFixed(1)} L ${x3.toFixed(1)} ${y3.toFixed(1)} A ${rIn} ${rIn} 0 ${large} 0 ${x4.toFixed(1)} ${y4.toFixed(1)} Z`;
  }

  function svgEl(tag, attrs = {}) {
    const el = document.createElementNS("http://www.w3.org/2000/svg", tag);
    for (const [k, v] of Object.entries(attrs)) el.setAttribute(k, String(v));
    return el;
  }

  function renderRadial() {
    if (!radialSvg) return;
    radialSvg.innerHTML = "";
    const W = 880;
    const H = 540;
    const data = LAYERS[layer];

    const pivotY = Math.max(210, Math.min(395, (thumbHeightPct / 100) * H));
    const innerR = 68;
    const thick = 39;
    const gapR = 9;
    const startDeg = -80;
    const sweepDeg = 90;
    const gapDeg = 4.0;

    ["left", "right"].forEach((side) => {
      const isLeft = side === "left";
      const pivotX = isLeft ? -14 : W + 14;
      const rings = data[side];
      let lowestY = pivotY + 26;

      rings.forEach((ringKeys, rIdx) => {
        const rIn = innerR + rIdx * (thick + gapR);
        const rOut = rIn + thick;
        const rMid = (rIn + rOut) * 0.5;
        const count = ringKeys.length;
        const step = (sweepDeg - gapDeg * (count - 1)) / count;

        ringKeys.forEach(([ch, sub], i) => {
          let a1, a2;
          if (isLeft) {
            a1 = startDeg + i * (step + gapDeg);
            a2 = a1 + step;
          } else {
            const mi = count - 1 - i;
            const m1 = startDeg + mi * (step + gapDeg);
            const m2 = m1 + step;
            a1 = 180 - m2;
            a2 = 180 - m1;
          }
          const midDeg = (a1 + a2) * 0.5;
          const [tx, ty] = polar(pivotX, pivotY, rMid, midDeg);
          const [, botY] = polar(pivotX, pivotY, rOut, isLeft ? a2 : a1);
          lowestY = Math.max(lowestY, botY);

          const g = svgEl("g", { class: "radial-key" });
          g.appendChild(svgEl("path", { d: arcSectorPath(pivotX, pivotY, rIn, rOut, a1, a2) }));

          const label = shifted && layer === "ALPHA" ? ch.toUpperCase() : ch;
          const t = svgEl("text", { x: tx.toFixed(1), y: (ty + 5).toFixed(1), "text-anchor": "middle", "font-size": "14.5" });
          t.textContent = label;
          g.appendChild(t);

          if (sub) {
            const st = svgEl("text", { x: tx.toFixed(1), y: (ty - 7).toFixed(1), "text-anchor": "middle", class: "sub" });
            st.textContent = sub;
            g.appendChild(st);
          }

          g.addEventListener("click", () => {
            g.classList.add("flash");
            setTimeout(() => g.classList.remove("flash"), 120);
            handleKeyInput(ch, null);
          });
          radialSvg.appendChild(g);
        });
      });

      // Gesture Hub
      const hubR = 23;
      const hubX = isLeft ? 34 : W - 34;
      const hubY = pivotY - 12;
      lowestY = Math.max(lowestY, hubY + hubR);

      const hub = svgEl("g", { class: "radial-hub" });
      hub.appendChild(svgEl("circle", { cx: hubX, cy: hubY, r: hubR }));
      const ht = svgEl("text", { x: hubX, y: hubY + 4, "text-anchor": "middle" });
      ht.textContent = isLeft ? "✦L" : "R✦";
      hub.appendChild(ht);
      hub.addEventListener("click", () => {
        if (isLeft) {
          const ts = new Date().toISOString().slice(0, 16).replace("T", " ");
          docText += `[${ts}] `;
          renderDoc();
          showHud("✦L Script: Insert ISO Timestamp");
        } else {
          const words = docText.trimEnd().split(/\s+/);
          const last = words.pop() || "flux";
          docText = (words.length ? words.join(" ") + " " : "") + "`" + last + "` ";
          renderDoc();
          showHud("R✦ Script: Wrap Word in Backticks");
        }
      });
      radialSvg.appendChild(hub);

      // Thumb Cluster strictly below lowest arc key
      const cluster = isLeft ? data.lCluster : data.rCluster;
      const cw = 42;
      const chH = 34;
      const cGap = 8;
      const totalW = cluster.length * cw + (cluster.length - 1) * cGap;
      const startX = isLeft ? 14 : W - 14 - totalW;
      const cTop = lowestY + 12;

      cluster.forEach((item, idx) => {
        const x = startX + idx * (cw + cGap);
        const g = svgEl("g", { class: "radial-key is-mod" });
        g.appendChild(svgEl("rect", { x, y: cTop, width: cw, height: chH, rx: 10 }));
        const t = svgEl("text", { x: x + cw / 2, y: cTop + 21, "text-anchor": "middle", "font-size": "12" });
        t.textContent = item.lbl;
        g.appendChild(t);
        g.addEventListener("click", () => handleKeyInput(null, item.act));
        radialSvg.appendChild(g);
      });
    });
  }

  function renderFolded() {
    if (!foldedKeysEl) return;
    foldedKeysEl.innerHTML = "";
    const rows =
      layer === "ALPHA"
        ? [
            ["1", "2", "3", "4", "5", "6", "7", "8", "9", "0"],
            ["q", "w", "e", "r", "t", "y", "u", "i", "o", "p"],
            ["a", "s", "d", "f", "g", "h", "j", "k", "l"],
            [{ lbl: "⇧", act: "SHIFT", w: 1.4 }, "z", "x", "c", "v", "b", "n", "m", { lbl: "⌫", act: "BKSP", w: 1.4 }],
            [{ lbl: "?123", act: "SYM1", w: 1.3 }, { lbl: "🌐", act: "GLOBE" }, ",", { lbl: "Flux Key", act: "SPACE", w: 3.4 }, ".", { lbl: "↵", act: "ENTER", w: 1.4 }],
          ]
        : [
            ["1", "2", "3", "4", "5", "6", "7", "8", "9", "0"],
            ["@", "#", "$", "_", "&", "-", "+", "(", ")", "/"],
            [{ lbl: "=\\<", act: "SYM2", w: 1.4 }, "*", "\"", "'", ":", ";", "!", "?", { lbl: "⌫", act: "BKSP", w: 1.4 }],
            [{ lbl: "ABC", act: "ALPHA", w: 1.4 }, { lbl: "🌐", act: "GLOBE" }, ",", { lbl: "space", act: "SPACE", w: 3.5 }, ".", { lbl: "↵", act: "ENTER", w: 1.4 }],
          ];

    rows.forEach((r) => {
      const rowEl = document.createElement("div");
      rowEl.className = "folded-row";
      r.forEach((k) => {
        const btn = document.createElement("button");
        btn.type = "button";
        if (typeof k === "string") {
          btn.className = "f-key";
          btn.textContent = shifted && layer === "ALPHA" ? k.toUpperCase() : k;
          btn.addEventListener("click", () => handleKeyInput(k, null));
        } else {
          btn.className = "f-key mod";
          btn.textContent = k.lbl;
          if (k.w) btn.style.flex = String(k.w);
          btn.addEventListener("click", () => handleKeyInput(null, k.act));
        }
        rowEl.appendChild(btn);
      });
      foldedKeysEl.appendChild(rowEl);
    });
  }

  function renderKeyboards() {
    if (posture === "unfolded") {
      radialOverlay.hidden = false;
      foldedIme.hidden = true;
      heightWrap.style.display = "flex";
      hingeLabel.textContent = `UNFOLDED · RADIAL ARC (${layer})`;
      renderRadial();
    } else {
      radialOverlay.hidden = true;
      foldedIme.hidden = false;
      heightWrap.style.display = "none";
      hingeLabel.textContent = "FOLDED · PREDICTIVE COVER";
      renderFolded();
    }
  }

  function setPosture(next) {
    posture = next;
    stage.setAttribute("data-posture", next);
    document.querySelectorAll(".seg-btn").forEach((b) => {
      const match = b.getAttribute("data-posture") === next;
      b.classList.toggle("active", match);
      b.setAttribute("aria-selected", String(match));
    });
    renderKeyboards();
  }

  document.querySelectorAll(".seg-btn").forEach((b) => {
    b.addEventListener("click", () => setPosture(b.getAttribute("data-posture")));
  });

  document.getElementById("pillPostureToggle")?.addEventListener("click", () => setPosture("folded"));
  document.getElementById("foldedToUnfolded")?.addEventListener("click", () => setPosture("unfolded"));
  document.getElementById("pillClearDoc")?.addEventListener("click", () => {
    docText = "Flux Key hugs the edges while your content stays wide open.\n";
    renderDoc();
  });

  document.querySelectorAll(".pill-sug, .folded-sug").forEach((btn) => {
    btn.addEventListener("click", () => {
      docText += btn.getAttribute("data-word") + " ";
      renderDoc();
    });
  });

  heightSlider?.addEventListener("input", () => {
    thumbHeightPct = Number(heightSlider.value);
    heightVal.textContent = `${thumbHeightPct}%`;
    renderRadial();
  });

  document.querySelectorAll(".swatch-btn").forEach((b) => {
    b.addEventListener("click", () => {
      const th = b.getAttribute("data-sim-theme");
      stage.setAttribute("data-theme", th);
      document.querySelectorAll(".swatch-btn").forEach((x) => x.classList.toggle("active", x === b));
    });
  });

  passBtn?.addEventListener("click", () => {
    passCount += 1;
    passCountEl.textContent = String(passCount);
    showHud("✓ Touch passed right through the center gap!");
  });

  renderDoc();
  renderKeyboards();

  // ---- Interactive Mini Keycap Customizer ----
  const miniCluster = document.getElementById("customMiniCluster");
  const custSize = document.getElementById("custSize");
  const custGap = document.getElementById("custGap");
  const custRadius = document.getElementById("custRadius");
  const custSizeVal = document.getElementById("custSizeVal");
  const custGapVal = document.getElementById("custGapVal");
  const custRadiusVal = document.getElementById("custRadiusVal");

  function updateCustomPreview() {
    if (!miniCluster) return;
    const s = Number(custSize.value);
    const g = Number(custGap.value);
    const r = Number(custRadius.value);
    custSizeVal.textContent = `${s}%`;
    custGapVal.textContent = `${g}px`;
    custRadiusVal.textContent = `${r}px`;
    miniCluster.style.setProperty("--k-scale", String(s / 100));
    miniCluster.style.setProperty("--k-gap", `${g}px`);
    miniCluster.style.setProperty("--k-radius", `${r}px`);
  }

  [custSize, custGap, custRadius].forEach((el) => el?.addEventListener("input", updateCustomPreview));
  document.querySelectorAll(".pdot").forEach((dot) => {
    dot.addEventListener("click", () => {
      const col = dot.getAttribute("data-accent");
      miniCluster.style.setProperty("--k-accent", col);
      document.querySelectorAll(".pdot").forEach((d) => d.classList.toggle("active", d === dot));
    });
  });
  updateCustomPreview();

  // ---- Interactive Flux Script Lab ----
  const SCRIPTS = {
    wrap: {
      binding: "RIGHT THUMB · SWIPE LEFT",
      input: "radial thumb arc",
      code: `let sel = getSelection();
if (len(sel) == 0) {
  insert("\`\`");
  moveCursor(-1);
} else if (contains(sel, "\\n")) {
  replaceSelection("\`\`\`\\n" + sel + "\\n\`\`\`");
} else {
  replaceSelection("\`" + sel + "\`");
}`,
      run(inp) {
        if (!inp) return { out: "`` (cursor inside)", steps: 14 };
        return inp.includes("\n")
          ? { out: "```\n" + inp + "\n```", steps: 19 }
          : { out: "`" + inp + "`", steps: 17 };
      },
    },
    cleanUrl: {
      binding: "RIGHT THUMB · SWIPE RIGHT",
      input: "https://fluxkey.app/guide?utm_source=social&ref=fold&fbclid=xyz987",
      code: `let clip = trim(getClipboard());
let cleaned = regexReplace(clip, "([?&])(utm_[^=&]+|fbclid|gclid)=[^&]*", "$1");
cleaned = regexReplace(cleaned, "\\\\?&+", "?");
cleaned = regexReplace(cleaned, "&&+", "&");
cleaned = regexReplace(cleaned, "[?&]$", "");
insert(cleaned);`,
      run(inp) {
        let c = inp.trim().replace(/([?&])(utm_[^=&]+|fbclid|gclid)=[^&]*/g, "$1");
        c = c.replace(/\?&+/g, "?").replace(/&&+/g, "&").replace(/[?&]$/, "");
        return { out: c, steps: 28 };
      },
    },
    timestamp: {
      binding: "LEFT THUMB · HUB TAP (✦L)",
      input: "Shipped release build at ",
      code: `let ts = now("yyyy-MM-dd HH:mm");
insert(ts);`,
      run(inp) {
        const ts = new Date().toISOString().slice(0, 16).replace("T", " ");
        return { out: inp + ts, steps: 9 };
      },
    },
    case: {
      binding: "LEFT THUMB · SWIPE UP-RIGHT",
      input: "flux foldable keyboard",
      code: `let sel = getSelection();
if (sel == upper(sel)) {
  replaceSelection(lower(sel));
} else if (sel == lower(sel)) {
  replaceSelection(title(sel));
} else {
  replaceSelection(upper(sel));
}`,
      run(inp) {
        if (inp === inp.toUpperCase()) return { out: inp.toLowerCase(), steps: 15 };
        if (inp === inp.toLowerCase()) {
          return {
            out: inp.replace(/\b\w/g, (m) => m.toUpperCase()),
            steps: 18,
          };
        }
        return { out: inp.toUpperCase(), steps: 16 };
      },
    },
    intent: {
      binding: "RIGHT THUMB · SWIPE UP-LEFT",
      input: "Pixel Pro Fold ergonomic split keyboard",
      code: `let query = trim(getSelection());
if (len(query) == 0) {
  query = trim(getClipboard());
}
openUrl("https://duckduckgo.com/?q=" + replace(query, " ", "+"));`,
      run(inp) {
        const q = encodeURIComponent(inp.trim());
        return {
          out: `Intent ACTION_VIEW dispatched:\nhttps://duckduckgo.com/?q=${q}`,
          steps: 21,
        };
      },
    },
  };

  let activeScriptKey = "wrap";
  const bindingBadge = document.getElementById("scriptBindingBadge");
  const scriptCodeView = document.getElementById("scriptCodeView");
  const sandboxInput = document.getElementById("sandboxInput");
  const sandboxOutput = document.getElementById("sandboxOutput");
  const sandboxMeta = document.getElementById("sandboxMeta");

  function loadScriptTab(key) {
    activeScriptKey = key;
    const sc = SCRIPTS[key];
    bindingBadge.textContent = sc.binding;
    scriptCodeView.textContent = sc.code;
    sandboxInput.value = sc.input;
    const res = sc.run(sc.input);
    sandboxOutput.textContent = res.out;
    sandboxMeta.textContent = `Executed in 1ms · ${res.steps} AST ops · sandboxed`;
    document.querySelectorAll(".script-tab").forEach((t) =>
      t.classList.toggle("active", t.getAttribute("data-script") === key),
    );
  }

  document.querySelectorAll(".script-tab").forEach((tab) => {
    tab.addEventListener("click", () => loadScriptTab(tab.getAttribute("data-script")));
  });

  document.getElementById("runScriptBtn")?.addEventListener("click", () => {
    const sc = SCRIPTS[activeScriptKey];
    const res = sc.run(sandboxInput.value);
    sandboxOutput.textContent = res.out;
    sandboxMeta.textContent = `OK · ${res.steps} AST ops · 1ms · output updated`;
    if (activeScriptKey === "case") {
      sandboxInput.value = res.out;
    }
  });

  loadScriptTab("wrap");

  // Copy Deploy Commands
  const copyBtn = document.getElementById("copyDeployBtn");
  const deployCmds = document.getElementById("deployCmds");
  copyBtn?.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(deployCmds.textContent);
      copyBtn.textContent = "Copied!";
      setTimeout(() => {
        copyBtn.textContent = "Copy commands";
      }, 1500);
    } catch {
      copyBtn.textContent = "Select & copy";
    }
  });
})();
