import { existsSync, readFileSync, readdirSync, writeFileSync } from "node:fs";
import { dirname, relative, resolve, sep } from "node:path";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("../../", import.meta.url));
const catalog = {
  "README.md": ["Guide", "project entry, Android"],
  "android/docs/privacy_and_maintenance.md": ["Wiki", "privacy, support, Qwen 4"],
  "android/docs/privacy_and_maintenance.html": ["Wiki", "offline, privacy"],
  "android/docs/releases/Release_Receipt.json": ["Evidence", "tests, source revision"],
  "android/docs/releases/Apk_Verification.json": ["Evidence", "signature, hashes"],
  "android/docs/releases/Runtime_SBOM.json": ["Evidence", "Maven, native libraries"],
  "android/docs/releases/Advisory_Summary.json": ["Evidence", "OSV, review scope"],
  "android/docs/releases/SHA256SUMS.txt": ["Release", "installer checksum"],
  ".github/ISSUE_TEMPLATE/android_bug.yml": ["Feedback", "Android, bug"],
  ".github/ISSUE_TEMPLATE/android_feature.yml": ["Feedback", "Android, feature"],
  "android/README.md": ["Guide", "Android, setup"],
  "android/docs/index.html": ["Guide", "offline, setup"],
  "android/docs/releases/v2.2.1.md": ["Release", "2.2.1, acceptance"],
  "android/docs/releases/v2.2.1.html": ["Release", "2.2.1, offline"],
  "android/docs/releases/v2.3.0.md": ["Release", "2.3.0, test release"],
  "android/docs/releases/v2.3.0.html": ["Release", "2.3.0, offline"],
  "android/docs/doc_index.md": ["Index", "documentation, Markdown"],
  "android/docs/doc_index.html": ["Index", "documentation, HTML"],
  "android/docs/release.canvas": ["Index", "release, mind map"],
  "android/docs/build_release_docs.mjs": ["Index", "generator, audit"],
};

const escapeHtml = text => text.replaceAll("&", "&amp;").replaceAll("<", "&lt;")
  .replaceAll(">", "&gt;").replaceAll('"', "&quot;");
function linkPath(path, from, to) {
  if (/^https:\/\//.test(path)) return path;
  const absolute = resolve(root, dirname(from), path);
  if (!existsSync(absolute) && !catalog[relative(root, absolute).split(sep).join("/")]) {
    throw new Error("Broken document link " + path + " in " + from);
  }
  return relative(resolve(root, dirname(to)), absolute).split(sep).join("/");
}
function inline(value, from, to) {
  return escapeHtml(value)
    .replace(/\[([^\]]+)\]\(([^)]+)\)/g, (_, label, url) => '<a href="' + linkPath(url, from, to) + '">' + label + '</a>')
    .replace(/\x60([^\x60]+)\x60/g, "<code>$1</code>")
    .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>");
}
function render(markdown, from, to) {
  const lines = markdown.trim().split(/\r?\n/);
  let html = "", paragraph = [];
  const flush = () => {
    if (paragraph.length) html += "<p>" + inline(paragraph.join(" "), from, to) + "</p>\n";
    paragraph = [];
  };
  for (let index = 0; index < lines.length; index++) {
    const line = lines[index];
    if (!line.trim()) { flush(); continue; }
    const heading = /^(#{1,3}) (.*)$/.exec(line);
    if (heading) {
      flush();
      const level = heading[1].length;
      html += "<h" + level + ">" + inline(heading[2], from, to) + "</h" + level + ">\n";
    } else if (/^(\d+\. |\- )/.test(line)) {
      flush();
      const ordered = /^\d/.test(line);
      const tag = ordered ? "ol" : "ul";
      const marker = ordered ? /^\d+\. / : /^\- /;
      html += "<" + tag + ">";
      while (index < lines.length && marker.test(lines[index])) {
        html += "<li>" + inline(lines[index++].replace(marker, ""), from, to) + "</li>";
      }
      index--;
      html += "</" + tag + ">\n";
    } else if (line.startsWith("|")) {
      flush();
      const row = (value, tag) => "<tr>" + value.split("|").slice(1, -1)
        .map(cell => "<" + tag + ">" + inline(cell.trim(), from, to) + "</" + tag + ">").join("") + "</tr>";
      html += "<table><thead>" + row(line, "th") + "</thead><tbody>";
      index += 2;
      while (index < lines.length && lines[index].startsWith("|")) html += row(lines[index++], "td");
      index--;
      html += "</tbody></table>\n";
    } else paragraph.push(line);
  }
  flush();
  return html;
}
const shell = (title, content) => '<!doctype html>\n<html lang="en"><meta charset="utf-8">' +
  '<meta name="viewport" content="width=device-width, initial-scale=1">' +
  "<title>" + title + "</title><style>" +
  "html{color-scheme:light dark}body{margin:0;background:Canvas;color:CanvasText;font:1rem/1.62 system-ui,sans-serif}" +
  "main{max-width:50rem;margin:auto;padding:clamp(1rem,5vw,3rem)}h1{font-size:clamp(2rem,6vw,3.25rem);line-height:1.05;letter-spacing:-.035em}" +
  "h2{margin-top:2.15rem;border-top:1px solid color-mix(in srgb,CanvasText 22%,Canvas);padding-top:1rem}" +
  "p,li{max-width:72ch}a{color:LinkText}li+li{margin-top:.4rem}code{overflow-wrap:anywhere}" +
  "table{border-collapse:collapse;width:100%;margin-block:1rem}th,td{padding:.6em;text-align:left;border-bottom:1px solid GrayText}" +
  "svg{display:block;width:100%;height:auto;margin-top:1rem}td{overflow-wrap:anywhere}</style><main>" + content + "</main></html>\n";
function document(from, to, title) {
  const text = readFileSync(resolve(root, from), "utf8");
  writeFileSync(resolve(root, to), shell(title, render(text, from, to)));
}
document("android/README.md", "android/docs/index.html", "AI Call Notes for Android");
document("android/docs/releases/v2.2.1.md", "android/docs/releases/v2.2.1.html", "AI Call Notes 2.2.1");
document("android/docs/releases/v2.3.0.md", "android/docs/releases/v2.3.0.html", "AI Call Notes 2.3.0");
document("android/docs/privacy_and_maintenance.md", "android/docs/privacy_and_maintenance.html", "Android privacy and maintenance wiki");

const index = "android/docs/doc_index.md";
const rows = Object.entries(catalog).map(([path, [category, tags]]) =>
  "| [" + path + "](" + linkPath(relative(resolve(root, dirname(index)), resolve(root, path)).split(sep).join("/"), index, index) +
  ") | " + category + " | " + tags + " |");
const mind = {
  nodes: [
    {id:"guide", type:"file", file:"android/README.md", x:0, y:0, width:300, height:130},
    {id:"release", type:"file", file:"android/docs/releases/v2.3.0.md", x:400, y:0, width:300, height:130},
    {id:"privacy", type:"file", file:"android/docs/privacy_and_maintenance.md", x:400, y:220, width:300, height:130},
    {id:"feedback", type:"text", text:"Use public Issues with fictional examples and no personal data.",
      x:0, y:220, width:300, height:130},
  ],
  edges: [
    {id:"guideRelease", fromNode:"guide", fromSide:"right", toNode:"release", toSide:"left"},
    {id:"releasePrivacy", fromNode:"release", fromSide:"bottom", toNode:"privacy", toSide:"top"},
    {id:"guideFeedback", fromNode:"guide", fromSide:"bottom", toNode:"feedback", toSide:"top"},
  ],
};
writeFileSync(resolve(root, "android/docs/release.canvas"), JSON.stringify(mind, null, 2) + "\n");
const diagram = '<svg viewBox="0 0 650 155" role="img" aria-label="Android guide links to release notes and feedback templates">' +
  '<path d="M175 76H310M310 38V120M310 38H435M310 120H435" fill="none" stroke="currentColor" stroke-width="2"/>' +
  '<g fill="Canvas" stroke="currentColor"><rect x="20" y="44" width="155" height="62" rx="8"/>' +
  '<rect x="435" y="8" width="185" height="62" rx="8"/><rect x="435" y="90" width="185" height="62" rx="8"/></g>' +
  '<g fill="currentColor" text-anchor="middle"><text x="97" y="82">Android guide</text><text x="527" y="45">Release notes</text>' +
  '<text x="527" y="127">Feedback templates</text></g></svg>';
const now = new Date().toISOString().slice(0, 10);
const md = "# Android release documentation index\n\nVersions 2.2.1 and 2.3.0.\n\nAudit " + now +
  ". " + rows.length + " categorized files with tags and links.\n\n| File | Category | Tags |\n| --- | --- | --- |\n" +
  rows.join("\n") + "\n";
writeFileSync(resolve(root, index), md);
writeFileSync(resolve(root, "android/docs/doc_index.html"), shell("Android release documentation index",
  render(md, index, "android/docs/doc_index.html") + "<h2>Documentation map</h2>" + diagram));

const actual = readdirSync(root, {recursive:true, withFileTypes:true})
  .filter(file => file.isFile()).map(file => relative(root, resolve(file.parentPath ?? file.path, file.name)).split(sep).join("/"));
const missing = Object.keys(catalog).filter(name => !actual.includes(name));
const managed = name => name.startsWith("android/docs/releases/") || /^\.github\/ISSUE_TEMPLATE\/android_.*\.yml$/.test(name);
const uncategorized = actual.filter(name => managed(name) && !catalog[name]);
if (missing.length || uncategorized.length || Object.values(catalog).some(value => value.some(text => !text))) {
  throw new Error(JSON.stringify({missing, uncategorized}));
}
console.log("PASS " + Object.keys(catalog).length + " indexed files with links and tags");
