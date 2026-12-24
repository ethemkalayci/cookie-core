"use strict";
const $ = (q) => document.querySelector(q),
  dialog = $("#dialog");
if (location.hash) {
  sessionStorage.keyAdmin = location.hash.slice(1);
  history.replaceState(null, "", "/");
}
const key = sessionStorage.keyAdmin;
const icons = {
  eye: "M2 12Q12 -3 22 12Q12 27 2 12Z M9 12a3 3 0 1 1 6 0a3 3 0 1 1 -6 0",
  closed: "M2 12Q12 -3 22 12Q12 27 2 12Z M2 2L22 22",
  home: "M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z",
  update: "M12 16V3m-5 5 5-5 5 5M4 14v5q0 2 2 2h12q2 0 2-2v-5",
  news: "M3 9h5l12-5v16L8 15H3z M8 9v6m-3 0 2 6h4l-2-6",
  instances:
    "M12 2 2 7.5v10L12 23l10-5.5v-10z M2 7.5 12 13l10-5.5M12 13v10M7 5l10 5.5",
  log: "M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5m4-1v6l4 2",
  refresh: "M3 11a9 9 0 0 1 15-6l3 3V3m0 5h-5m5 5a9 9 0 0 1-15 6l-3-3v5m0-5h5",
  draft: "M4 4h9M4 4v16h16v-8M9 15l1-4L19 2l3 3-9 9z",
  right: "m9 6 6 6-6 6",
  add: "M12 5v14M5 12h14",
  close: "M6 6l12 12M6 18 18 6",
  folder: "M2 5h8l2 3h10v12H2z",
  copy: "M8 8h13v13H8z M16 5V2H3v14h2",
};
const icon = (k) =>
  k
    ? `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${icons[k]}"/></svg>`
    : "";
const esc = (s) =>
  String(s ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
const btn = (a, t, i = "", cls = "") =>
  `<button type="button" class="${cls}" data-action="${a}" aria-label="${esc(t)}">${icon(i)}${cls === "icon" ? "" : esc(t)}</button>`;
const routes = {
  home: "Vue d’ensemble",
  update: "Mises à jour",
  news: "Annonces",
  instances: "Modpacks",
  drafts: "Brouillons",
  log: "Historique",
};
const plural = (k) => (k === "news" ? "annonce" : "modpack");
const url = (v) =>
  `https://github.com/ethemkalayci/cookie-core/releases/download/v${v}/CookieCore-Setup-${v}-x64.exe`;
const date = (s) => s?.split("-").reverse().join("/");
const today = () => new Date().toLocaleDateString("sv-SE");
let S,
  page = "home",
  filter = "all",
  query = "",
  updateDraft = null,
  pending = null,
  uploading = false,
  opBusy = false,
  localError = "";
async function request(path, body) {
  const res = await fetch(path, {
    method: "POST",
    headers: { "X-Admin": key || "" },
    body,
  });
  const data = await res.json();
  if (!res.ok) throw Error(data.error || "Requête refusée");
  return data;
}
const post = (p) => request("/api", JSON.stringify(p));
function feedback(text, error = false, wait = false) {
  $("#feedback").innerHTML =
    `<div class="notice row ${error ? "error" : wait ? "hint" : ""}">${wait ? '<span class="loader"></span>' : ""}${esc(text)}</div>`;
}
const jobs = {
  build: "Compilation et tests en cours…",
  sync: "Lecture de GitHub…",
  publish: "Envoi du contenu sur GitHub…",
  sign: "Signature et vérification…",
  send: "Envoi de la version sur GitHub…",
  verify: "Vérification du téléchargement public…",
};
async function run(op, args = {}) {
  if (opBusy) return;
  opBusy = true;
  localError = "";
  try {
    await post({ op, revision: S.revision, ...args });
    await poll();
  } catch (e) {
    localError = e.message;
    feedback(e.message, true);
  } finally {
    opBusy = false;
  }
}
async function poll() {
  do {
    S = await post({ op: "state" });
    if (!S.busy) break;
    feedback(jobs[S.busy] || "Traitement en cours…", false, true);
    $("#view").inert = $("#actions").inert = $("#nav").inert = true;
    await new Promise((resolve) => setTimeout(resolve, 650));
  } while (true);
  $("#view").inert = $("#actions").inert = $("#nav").inert = false;
  render();
  if (S.status.message) {
    feedback(S.status.message, S.status.error);
    if (!S.status.error) {
      const message = $("#feedback").firstElementChild;
      setTimeout(() => message.remove(), 4500);
    }
  }
}
function records(k) {
  const result = new Map();
  for (const h of Object.values(S.hidden))
    if (h.kind === k) result.set(h.row.id, { ...h, state: "hidden" });
  for (const r of S.data[k]?.rows || [])
    result.set(r.id, { row: r, state: r.visible === false ? "hidden" : "live", kind: k });
  for (const d of Object.values(S.drafts))
    if (d.kind === k) result.set(d.row.id, { ...d, state: "draft" });
  return [...result.values()].sort((a, b) =>
    k === "news"
      ? b.row.publicationDate.localeCompare(a.row.publicationDate) ||
        b.row.id - a.row.id
      : a.row.id - b.row.id,
  );
}
const itemName = (r) => r.titre || r.name;
const meta = (r) =>
  r.titre
    ? esc(r.categorie) + " · " + date(r.publicationDate)
    : esc(r.modLoader) + " · " + esc(r.minecraftVersion);
const picture = (d) =>
  d.picture ? "/image/" + d.picture : d.row.imageUrl || d.row.imagePath || "";
function img(d, cls) {
  const src = picture(d);
  return `<img class="${cls}" alt="" src="${esc(src.startsWith("https://ethemkalayci.github.io/") || src.startsWith("/image/") ? src : "/logo.png")}">`;
}
function badge(d) {
  if (
    d.kind === "instances" &&
    !d.hide &&
    d.state !== "hidden" && d.row.visible !== false &&
    (!d.row.downloadUrl || !d.row.sha256)
  )
    return `<span class="badge pending">${d.state === "live" ? "Visible · indisponible" : "Brouillon · ZIP manquant"}</span>`;
  const label = d.hide
    ? "Masquage à publier"
    : d.state==="draft" && d.row.visible===false ? "Brouillon · Masqué" : { live: "Visible", hidden: "Masqué", draft: "Brouillon" }[d.state];
  return `<span class="badge ${d.state === "draft" ? "pending" : d.state === "hidden" ? "hidden" : ""}">${label}</span>`;
}
function panel(k) {
  return (
    `<div class="panel"><div class="between"><h2>${routes[k]}</h2>${btn("go:" + k, "Tout voir", "right", "ghost")}</div>` +
    (records(k)
      .slice(0, 3)
      .map(
        (d) =>
          `<div class="entry">${img(d, "thumb")}<div class="info"><b title="${esc(itemName(d.row))}">${esc(itemName(d.row))}</b><small>${meta(d.row)}</small></div>${d.state !== "live" ? badge(d) : ""}${btn("edit:" + k + ":" + d.row.id, "Modifier " + itemName(d.row), "right", "icon")}</div>`,
      )
      .join("") || '<p class="empty">Aucune fiche</p>') +
    "</div>"
  );
}
function home() {
  const preparing = ["ready", "signed"].includes(S.release.stage);
  return `<div class="hero">
 <img class="landscape" src="/world.webp" alt="">
 <div class="eyebrow"><span class="dot ${S.latest ? "" : "off"}"></span>Canal stable · Windows x64</div>
 <h2>Cookie Core <span>${esc(S.latest || "")}</span></h2>
 <p>${preparing ? "Version " + esc(S.release.version) + (S.release.stage === "ready" ? " à tester" : " signée, prête à publier") : S.latest ? "Version disponible pour les joueurs" : "Actualise les données pour retrouver la version publiée."}</p>
 <div class="actions">${btn("go:update", preparing ? "Reprendre la mise à jour" : "Préparer une version", "update", "primary")}${S.latest ? btn("copy", "Copier le lien", "copy") : ""}</div>
 </div>
 <div class="cards">${[
   ["news", S.data.news?.rows.filter(r=>r.visible!==false).length, "Annonce publiée", "Annonces publiées"],
   ["instances", S.data.instances?.rows.filter(r=>r.visible!==false).length, "Modpack publié", "Modpacks publiés"],
   ["draft", Object.keys(S.drafts).length, "Brouillon local", "Brouillons locaux"],
 ].map(([k, count, one, many]) =>
   `<button class="card" data-action="go:${k === "draft" ? "drafts" : k}"><span class="tile ${k}">${icon(k)}</span>
    <span><strong>${count ?? "—"}</strong><small>${count === 1 ? one : many}</small></span>${icon("right")}</button>`
 ).join("")}</div>
 <div class="split">${panel("news")}${panel("instances")}</div>`;
}
function cards(q = "") {
  const kinds = page === "drafts" ? ["news", "instances"] : [page];
  const rows = kinds
    .flatMap(records)
    .filter(
      (d) =>
        (page !== "drafts" || d.state === "draft") &&
        (filter === "all" || d.state === filter) &&
        [itemName(d.row), meta(d.row), d.row.modpackVersion]
          .join(" ")
          .toLowerCase()
          .includes(q.toLowerCase()),
    );
  return (
    rows
      .map((d) => {
        const r = d.row,
          k = d.kind,
          id = k + ":" + r.id;
        const description = r.titre
          ? r.description
          : `Minecraft ${r.minecraftVersion} · ${r.modLoader} ${r.loaderVersion || ""} · ${r.downloadUrl ? "Téléchargement disponible" : "Sans archive"}`;
        return `<article class="card">${img(d, "cover")}<div class="body">
 <div class="between">${badge(d)}<small>${r.titre ? date(r.publicationDate) : "v" + esc(r.modpackVersion)}</small></div>
 <h2>${esc(itemName(r))}</h2><p>${esc(description)}</p>
 <div class="footer actions">${d.hide ? "" : btn("edit:" + id, "Modifier", "draft")}
 ${d.state === "draft" ? btn("publish:" + id, d.hide ? "Masquer" : "Publier", "", "primary") + btn("discard:" + id, "Annuler", "", "ghost") : d.state === "hidden" ? btn("unhide:" + id, "Démasquer", "closed", "ghost") : btn("hide:" + id, "Masquer", "eye", "ghost")}</div></div></article>`;
      })
      .join("") ||
    `<div class="empty wide">${page === "drafts" && !query ? "Aucun brouillon en attente." : "Aucun résultat pour cette sélection."}</div>`
  );
}
function catalog() {
  return `<div class="filters">${
    page === "drafts"
      ? ""
      : Object.entries({
          all: "Tout",
          live: "Visibles",
          draft: "Brouillons",
          hidden: "Masqués",
        })
          .map(([v, n]) =>
            btn("filter:" + v, n, "", filter === v ? "active" : ""),
          )
          .join("")
  }
 <input type="search" id="search" value="${esc(query)}" placeholder="Rechercher…   /" aria-label="Rechercher"></div><div class="grid" id="cards">${cards(query)}</div>`;
}
function updates() {
  const r = S.release,
    stage = r.stage,
    v = S.latest;
  let next = v ? v.split(".") : ["1", "0", "0"];
  next[2] = Number(next[2]) + 1;
  const order = ["ready", "signed", "published", "verified"].indexOf(stage) + 1;
  const action =
    stage === "ready"
      ? btn("sign", "Valider et signer", "draft", "primary")
      : stage === "signed"
        ? btn("send", "Publier sur GitHub", "update", "primary")
        : btn("verify", "Vérifier le canal", "refresh", "primary");
  return `<div class="steps">${["Compiler", "Tester et signer", "Publier", "Vérifier"].map((t, i) => `<div class="step ${i === Math.min(order, 3) ? "current" : ""}"><span>${i < order ? "✓" : i + 1}</span>${t}</div>`).join("")}</div>
 <div class="split"><div class="panel stack"><h2>Nouvelle version</h2>
 <label>Numéro de version<input id="version" value="${esc(stage && order < 3 ? r.version : next.join("."))}"></label>
 <label>Notes de version<textarea id="notes" rows="5" placeholder="Décris les changements pour tes joueurs…">${esc(order > 0 && order < 3 ? r.notes : S.releaseDraft?.version === next.join(".") ? S.releaseDraft.notes : "")}</textarea></label>
 <small>La compilation utilise le code local et les ressources suivies par Git. Aucun envoi à cette étape.</small>
 <div class="actions">${btn("build", "Compiler et tester", "update", "primary")}${S.logs ? btn("logs", "Journal", "", "ghost") : ""}</div></div>
 <div class="stack"><div class="panel"><div class="between"><h2>Version publique</h2><span class="badge">Windows x64</span></div>
 <h1>${esc(v || "—")}</h1><p>${S.signer ? "Clé locale détectée" : "Clé de signature absente"} · ${S.pwsh ? "PowerShell détecté" : "PowerShell 7 requis"}</p><div class="actions section">${v ? btn("copy", "Copier le lien", "copy") : ""}<a class="btn" target="_blank" rel="noopener" href="https://github.com/ethemkalayci/cookie-core/releases">GitHub Releases ↗</a></div></div>
 ${
   stage
     ? `<div class="panel stack"><h2>Version ${esc(r.version)}</h2><b>${["", "À tester", "Signée", "Publiée", "Canal vérifié"][order]}</b>
 ${r.blocked ? '<div class="hint warn">Lancement natif bloqué sur ce PC. Tester le fichier exact dans la VM avant signature.</div>' : ""}
 <div><small>SHA-256 de l’installateur</small><code class="hash">${esc(r.hash)}</code></div>
 <div class="actions">${btn("folder", "Dossier", "folder")}${action}</div></div>`
     : '<div class="panel"><h2>Avant de publier</h2><p>Teste l’installateur dans la VM. Valide son empreinte et signe la version. Après publication, vérifie le canal de mise à jour.</p></div>'
 }
 </div></div>`;
}
function render() {
  $("#nav").innerHTML = Object.entries(routes)
    .map(([k, t]) => btn("go:" + k, t, k === "drafts" ? "draft" : k, page === k ? "active" : ""))
    .join("");
  $("#nav .active")?.setAttribute("aria-current", "page");
  const count = Object.keys(S.drafts).length;
  if (count) {
    const drafts = $('[data-action="go:drafts"]');
    drafts.insertAdjacentHTML("beforeend", `<span class="counter">${count}</span>`);
    drafts.setAttribute("aria-label", "Brouillons (" + count + ")");
  }
  $("#title").textContent = routes[page] || "Brouillons locaux";
  $("#subtitle").textContent =
    {
      news: "Journal du studio sur l’accueil du launcher",
      instances: "Catalogue des instances officielles",
      update: "Du code local à GitHub Releases",
      log: "Dernières opérations depuis ce PC",
      drafts: "Modifications en attente de publication",
    }[page] || "Gère le launcher et le contenu du site.";
  $("#actions").innerHTML =
    btn("sync", "Actualiser", "refresh") +
    (page === "home"
      ? btn("edit:news:0", "Nouvelle annonce", "add", "primary")
      : ["news", "instances"].includes(page)
        ? btn(
            "edit:" + page + ":0",
            page === "news" ? "Nouvelle annonce" : "Nouveau modpack",
            "add",
            "primary",
          )
        : "");
  $("#system").innerHTML =
    `<span class="dot ${S.synced ? "" : "off"}"></span>Session locale<p>${S.synced ? "Données du " + esc(S.synced) : "Données indisponibles"}</p>`;
  $("#view").innerHTML =
    page === "home"
      ? home()
      : page === "update"
        ? updates()
        : page === "log"
          ? '<div class="panel">' +
            (S.history
              .map(
                (h) =>
                  `<div class="entry history"><div><b>${esc(h.text)}</b><p>${esc(h.time)}</p></div></div>`,
              )
              .join("") || "<p>Aucune opération enregistrée.</p>") +
            "</div>"
          : catalog();
  if ($("#search")) {
    $("#search").oninput = (e) => {
      query = e.target.value;
      $("#cards").innerHTML = cards(query);
    };
  }
  if (page === "update") {
    const version = $("#version"), notes = $("#notes");
    const context = JSON.stringify([S.latest, S.release.version, S.release.hash, S.release.stage === "ready" || S.release.stage === "signed"]);
    if (updateDraft?.context === context) {
      version.value = updateDraft.version;
      notes.value = updateDraft.notes;
    }
    version.oninput = notes.oninput = () => {
      updateDraft = { context, version: version.value, notes: notes.value };
    };
  }
}
function modal(title, body, small = false) {
  dialog.className = small ? "confirm" : "";
  dialog.innerHTML = `<div class="between"><h2 id="modalTitle">${esc(title)}</h2>${btn("close", "Fermer", "close", "icon")}</div>${body}<div id="formMessage" role="alert"></div>`;
  dialog.showModal();
}
function ask(title, text, button, op, args = {}) {
  pending = () => run(op, args);
  modal(
    title,
    `<p>${esc(text)}</p><div class="actions footer">${btn("close", "Retour")}${btn("ok", button, "", "primary")}</div>`,
    true,
  );
}
function editor(k, id) {
  if (!S.data[k])
    return feedback("Actualise les données avant de créer une fiche.", true);
  const d = records(k).find((x) => x.row.id === id) || {},
    r = d.row || {},
    news = k === "news";
  let pictureName = d.picture || "",
    zipName = d.archive || "";
  const field = (
    n,
    title,
    type = "text",
    wide = false,
    required = true,
    value = r[n],
  ) =>
    `<label class="${wide ? "wide" : ""}">${title}<input name="${n}" type="${type}" value="${esc(value)}" ${required ? "required" : ""}></label>`;
  const img = news ? "imageUrl" : "imagePath";
  const file = (id, label, formats) =>
    `<label class="wide">${label}<input type="file" id="${id}" accept="${formats}"></label>`;
  const fields = news
    ? field("titre", "Titre", "text", true) +
      field(
        "categorie",
        "Catégorie",
        "text",
        false,
        true,
        r.categorie || "Annonce",
      ) +
      field(
        "publicationDate",
        "Date affichée",
        "date",
        false,
        true,
        r.publicationDate || today(),
      ) +
      `<label class="wide">Description<textarea name="description" rows="4" required>${esc(r.description)}</textarea></label>` +
      `<label class="wide">Lien externe HTTPS (facultatif)
        <input name="url" type="url" placeholder="https://…" value="${esc(r.url === S.articleBase + id ? "" : r.url)}">
        <small>Laisse ce champ vide pour ouvrir l’article Cookie Core. ${id ? "Son adresse sera " + esc(S.articleBase + id) : "Son adresse sera créée à l’enregistrement du brouillon."}</small>
      </label>`
    : field("name", "Nom") +
      field("description", "Description", "text", true, false) +
      field(
        "modpackVersion",
        "Version du modpack",
        "text",
        false,
        true,
        r.modpackVersion || "1.0.0",
      ) +
      file("pack", "Export Prism • ZIP de moins de 2 Gio", ".zip") +
      '<small class="wide">Pour publier, importe un ZIP Prism ou indique son lien HTTPS et son SHA-256. Une image peut être ajoutée séparément.</small>' +
      field("minecraftVersion", "Version Minecraft") +
      `<label>Loader<select name="modLoader">${["VANILLA", "FABRIC", "QUILT", "FORGE", "NEOFORGE"].map((m) => `<option ${m === r.modLoader ? "selected" : ""}>${m}</option>`).join("")}</select></label>` +
      field("loaderVersion", "Version du loader", "text", true, false) +
      field("downloadUrl", "Adresse HTTPS du ZIP", "url", true, false) +
      field("sha256", "SHA-256", "text", true, false) +
      `<label class="wide">Image Discord Rich Presence<input name="discordAssetKey" maxlength="64" placeholder="ex. neodino" value="${esc(r.discordAssetKey)}"><small>Clé de la ressource graphique importée dans le Discord Developer Portal. Laisser vide pour utiliser le logo Cookie Core.</small></label>`;
  modal(
    (id ? "Modifier" : "Créer") + " " + (news ? "une annonce" : "un modpack"),
    `<form id="editForm"><div class="fields">${fields}
 ${field(img, "URL d’une image du catalogue Cookie Core", "url", true, false)}${file("pic", "Ou choisir une image • PNG ou JPEG, moins de 5 Mio", "image/jpeg,image/png")}
 <div id="preview" class="entry wide"></div><div class="wide hint">Le brouillon reste local. La publication applique la visibilité choisie à tous les joueurs, quelle que soit la date affichée.</div></div>
 <div class="actions footer">${btn("close", "Annuler")}<button class="primary" type="submit">Enregistrer le brouillon</button></div></form>`,
  );
  const form = $("#editForm"),
    f = form.elements;
  function preview() {
    const row = Object.fromEntries(new FormData(form));
    $("#preview").innerHTML =
      imgPreview(row) +
      `<div class="info"><b>${esc(itemName(row) || "Aperçu de la fiche")}</b><small>${esc(row.description || row.modLoader || "")}</small></div>`;
  }
  function imgPreview(row) {
    const src = pictureName ? "/image/" + pictureName : row[img];
    return `<img class="thumb" alt="" src="${esc(pictureName || src.startsWith("https://ethemkalayci.github.io/") ? src : "/logo.png")}">`;
  }
  function loader() {
    if (news) return;
    const vanilla = f.modLoader.value === "VANILLA";
    f.loaderVersion.disabled = vanilla;
    f.loaderVersion.required = !vanilla;
    if (vanilla) f.loaderVersion.value = "";
  }
  loader();
  preview();
  form.oninput = (e) => {
    if (e.target.name === img) {
      pictureName = "";
      $("#pic").value = "";
    }
    if (["sha256", "downloadUrl"].includes(e.target.name)) {
      zipName = "";
      $("#pack").value = "";
    }
    loader();
    preview();
  };
  async function upload(type, input) {
    const file = input.files[0];
    if (!file) return;
    const msg = $("#formMessage");
    msg.className = "hint";
    msg.textContent = "Analyse locale en cours…";
    msg.scrollIntoView({ block: "nearest" });
    uploading = true;
    form.inert = true;
    try {
      const data = await request("/" + type, file);
      if (type === "image") {
        pictureName = data.name;
        f[img].value =
          "https://ethemkalayci.github.io/cookie-core-data/" +
          k +
          "/images/" +
          data.name;
      } else {
        zipName = data.name;
        for (const [key, value] of Object.entries(data.info))
          f[key].value = value || "";
        const h = data.info.sha256;
        f.downloadUrl.value = `https://github.com/ethemkalayci/cookie-core-data/releases/download/pack-${h}/Prism-${h}.zip`;
        loader();
      }
      preview();
      msg.textContent = "Fichier prêt sur ce PC.";
    } catch (e) {
      input.value = "";
      msg.className = "hint error";
      msg.textContent = e.message;
      msg.scrollIntoView({ block: "nearest" });
    } finally {
      form.inert = false;
      uploading = false;
    }
  }
  $("#pic").onchange = (e) => upload("image", e.target);
  if (!news) $("#pack").onchange = (e) => upload("zip", e.target);
  form.onsubmit = async (e) => {
    e.preventDefault();
    const row = Object.fromEntries(new FormData(form));
    if (!news && Boolean(row.sha256) !== Boolean(row.downloadUrl))
      return ($("#formMessage").textContent =
        "Renseigne ensemble le lien et l’empreinte du ZIP.");
    form.inert = true;
    await run("save", {
      kind: k,
      id,
      row,
      picture: pictureName,
      archive: zipName,
    });
    form.inert = false;
    if (localError || S.status.error)
      $("#formMessage").textContent = localError || S.status.message;
    else dialog.close();
  };
}
dialog.oncancel = (e) => {
  if (uploading) e.preventDefault();
};
document.addEventListener("keydown", (e) => {
  if (e.key !== "/" || dialog.open || e.ctrlKey || e.metaKey || e.altKey ||
      e.target.matches("input,textarea,select") || !$("#search")) return;
  e.preventDefault();
  $("#search").focus();
});
document.addEventListener("click", async (e) => {
  const button = e.target.closest("[data-action]");
  if (!button || opBusy || uploading) return;
  const [op, k, n] = button.dataset.action.split(":"),
    id = Number(n);
  if (op === "close") {
    dialog.close();
    return;
  }
  if (op === "ok") {
    dialog.close();
    return pending();
  }
  if (op === "go") {
    page = k;
    filter = "all";
    query = "";
    $("#feedback").innerHTML = "";
    render();
    window.scrollTo(0, 0);
    return;
  }
  if (op === "filter") {
    filter = k;
    render();
    return;
  }
  if (op === "copy") {
    try {
      await navigator.clipboard.writeText(url(S.latest));
      feedback("Lien de téléchargement copié.");
    } catch {
      modal(
        "Lien de téléchargement",
        `<input readonly value="${esc(url(S.latest))}">`,
      );
    }
    return;
  }
  if (op === "edit") return editor(k, id);
  if (["hide", "unhide", "discard", "publish", "forget"].includes(op)) {
    const d = records(k).find((x) => x.row.id === id),
      name = itemName(d.row);
    if (
      op === "publish" &&
      k === "instances" &&
      !d.hide && d.row.visible !== false &&
      (!d.row.downloadUrl || !d.row.sha256)
    ) {
      modal(
        "Archive manquante",
        '<p>Cette fiche peut être enregistrée comme brouillon. Pour la publier, ajoute un ZIP Prism complet ou son adresse HTTPS et son SHA-256.</p><div class="actions footer">' +
          btn("close", "Fermer") +
          "</div>",
        true,
      );
      return;
    }
    if (op === "publish")
      return ask(
        d.hide || d.row.visible === false ? "Publier en mode masqué ?" : "Publier pour tous les joueurs ?",
        "« " +
          name +
          " »\n\n" +
          (d.hide || d.row.visible === false
            ? "La fiche reste dans le JSON public et sera masquée par les clients compatibles."
            : "La fiche sera envoyée sur GitHub et sera visible après actualisation du launcher." +
              (d.archive
                ? " Le ZIP sera rendu public. Confirme que tu peux redistribuer son contenu."
                : "") +
              (d.picture ? " L’image deviendra publique." : "") +
              (k === "instances" && !d.row.imagePath
                ? "\n\nAucune image sélectionnée. La fiche sera publiée sans illustration."
                : "") +
              (k === "news" ? "\n\nLien de l’annonce\n" + d.row.url : "")),
        d.hide ? "Masquer" : "Publier",
        op,
        { kind: k, id, approved: k + "-" + id },
      );
    return ask(
      {
        hide: "Masquer la fiche ?",
        unhide: "Démasquer la fiche ?",
        discard: "Abandonner ce brouillon ?",
        forget: "Supprimer la copie locale ?",
      }[op],
      "« " +
        name +
        " »\n\n" +
        (["hide", "unhide"].includes(op)
          ? "Un changement de visibilité sera préparé. Publie ensuite le brouillon pour le rendre effectif."
          : "Cette opération locale ne change pas le catalogue public."),
      "Confirmer",
      op,
      { kind: k, id },
    );
  }
  if (op === "build") {
    const version = $("#version").value,
      notes = $("#notes").value;
    return ask(
      "Compiler Cookie Core " + version + " ?",
      "Les tests peuvent prendre plusieurs minutes. Le nouveau candidat remplacera la sélection actuelle du panneau. Les anciens fichiers restent sur le disque.",
      "Compiler",
      op,
      { version, notes },
    );
  }
  if (
    (op === "sign" || op === "send") &&
    $("#version").value !== S.release.version
  )
    return feedback(
      "Le numéro saisi diffère de la version compilée. Vérifie le numéro ou recompile.",
      true,
    );
  if (op === "sign")
    return ask(
      "Signer la version " + S.release.version + " ?",
      "Confirme que tu as installé et testé cet EXE dans la VM. Empreinte SHA-256\n\n" +
        S.release.hash,
      "Testé, signer",
      op,
      { approved: S.release.hash, notes: $("#notes").value },
    );
  if (op === "send") {
    const notes = $("#notes").value.trim();
    if (!notes) return feedback("Ajoute les notes de version.", true);
    return ask(
      "Diffuser la " + S.release.version + " ?",
      "La version signée sera publique sur GitHub et sera installée automatiquement chez les joueurs équipés.\n\n" +
        notes,
      "Publier la version",
      op,
      { notes, approved: S.release.hash },
    );
  }
  await run(op);
});
document.addEventListener(
  "error",
  (e) => {
    if (
      e.target instanceof HTMLImageElement && e.target.classList.contains("landscape")
    ) {
      if (e.target.getAttribute("src") === "/world.webp")
        e.target.src = "https://ethemkalayci.github.io/cookie-core-data/world.webp";
      else e.target.hidden = true;
      return;
    }
    if (
      e.target instanceof HTMLImageElement &&
      !e.target.src.endsWith("/logo.png")
    )
      e.target.src = "/logo.png";
  },
  true,
);
(async () => {
  try {
    await poll();
    if (!S.busy) await run("sync");
    setInterval(() => {
      if (!document.hidden)
        post({ op: "state" }).catch(() =>
          feedback("Session terminée. Rouvre le panneau.", true),
        );
    }, 60000);
  } catch (e) {
    feedback(e.message, true);
  }
})();
