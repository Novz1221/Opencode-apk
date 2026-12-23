// OpenCode Android pkg installer — installs Termux .deb packages into $PREFIX.
// Ported from on-device fixes (2026-12-23): dependency resolution, path remapping,
// GNU/pax tar headers, zstd/gz/xz, and persistent git wrapper.
const REPO = "https://packages.termux.org/apt/termux-main";
const INDEX_URL = REPO + "/dists/stable/main/binary-aarch64/Packages.gz";
const PREFIX = process.env.PREFIX;
const XZ = process.env.OPENCODE_XZ;
const TMP = process.env.TMPDIR || "/data/local/tmp";
const fs = require("fs");
const path = require("path");
const zlib = require("zlib");
const dec = new TextDecoder();

const args = process.argv.slice(2);
const action = args[0];
const names = args.slice(1).filter(a => !a.startsWith("-"));
if (action !== "install" && action !== "add") {
  console.error("usage: pkg install <package> [package...] [-y]");
  process.exit(1);
}
if (!names.length) { console.error("pkg: nama paket kosong"); process.exit(1); }

function parseIndex(text) {
  const map = new Map();
  for (const block of text.split("\n\n")) {
    const name = block.match(/^Package:\s*(.+)$/m)?.[1]?.trim();
    if (!name) continue;
    map.set(name, {
      filename: block.match(/^Filename:\s*(.+)$/m)?.[1]?.trim(),
      depends: block.match(/^Depends:\s*(.+)$/m)?.[1]?.trim() || ""
    });
  }
  return map;
}

function depsOf(entry) {
  if (!entry || !entry.depends) return [];
  return entry.depends.split(",")
    .map(s => s.trim().split("|")[0].trim().replace(/\s*\(.*$/, ""))
    .filter(Boolean);
}

function resolveOrder(index, requested) {
  const order = [], seen = new Set();
  const dir = PREFIX + "/.installed";
  const installed = new Set(fs.existsSync(dir) ? fs.readdirSync(dir) : []);
  function visit(name, explicit) {
    if (seen.has(name)) return;
    if (installed.has(name) && !explicit) return;
    seen.add(name);
    const entry = index.get(name);
    if (!entry || !entry.filename) {
      if (explicit) console.log("pkg: paket tidak ditemukan: " + name);
      return;
    }
    for (const d of depsOf(entry)) visit(d, false);
    order.push(name);
  }
  for (const n of requested) visit(n, true);
  return order;
}

function mapRel(finalName) {
  let rel = finalName.replace(/^\.?\//, "");
  if (rel.startsWith("data/data/")) {
    const fi = rel.indexOf("/files/");
    if (fi >= 0) rel = rel.slice(fi + "/files/".length);
  }
  if (rel.startsWith("usr/")) rel = rel.slice(4);
  return rel;
}

function field(h, s, l) {
  return dec.decode(h.subarray(s, s + l)).replace(/\0.*$/, "").trim();
}

function extractTar(rawTar, destRoot) {
  const root = path.resolve(destRoot);
  let pos = 0, longName = null, longLink = null, paxPath = null, paxLink = null;
  while (pos + 512 <= rawTar.length) {
    const h = rawTar.subarray(pos, pos + 512);
    if (h.every(v => v === 0)) break;
    const fname = field(h, 0, 100);
    const size = parseInt(field(h, 124, 12), 8) || 0;
    const type = h[156] === 0 ? "0" : String.fromCharCode(h[156]);
    const linkname = field(h, 157, 100);
    pos += 512;
    const end = Math.min(pos + size, rawTar.length);
    if (size > 0 && pos < end) {
      if (type === "L") longName = dec.decode(rawTar.subarray(pos, end)).replace(/\0.*$/, "").trim();
      else if (type === "K") longLink = dec.decode(rawTar.subarray(pos, end)).replace(/\0.*$/, "").trim();
      else if (type === "x" || type === "g") {
        const rec = dec.decode(rawTar.subarray(pos, end));
        const p = rec.match(/\d+ path=([^\n]+)/);
        const l = rec.match(/\d+ linkpath=([^\n]+)/);
        if (p) paxPath = p[1];
        if (l) paxLink = l[1];
      } else {
        const finalName = paxPath || longName || fname;
        const finalLink = paxLink || longLink || linkname;
        paxPath = null; paxLink = null; longName = null; longLink = null;
        const dest = path.resolve(destRoot, mapRel(finalName));
        if (dest === root || dest.startsWith(root + path.sep)) {
          if (type === "5") fs.mkdirSync(dest, { recursive: true });
          else if (type === "0") {
            fs.mkdirSync(path.dirname(dest), { recursive: true });
            fs.writeFileSync(dest, rawTar.subarray(pos, end));
            fs.chmodSync(dest, 0o755);
          } else if (type === "2") {
            try {
              fs.mkdirSync(path.dirname(dest), { recursive: true });
              if (fs.existsSync(dest) || fs.lstatSync(dest, { throwIfNoEntry: false })) fs.unlinkSync(dest);
              fs.symlinkSync(finalLink, dest);
            } catch (e) {}
          }
        }
      }
    }
    pos += Math.ceil(size / 512) * 512;
  }
  return pos > 512;
}

async function installOne(index, name) {
  const entry = index.get(name);
  console.log("Mencari " + name + " di repo Termux…");
  const work = TMP + "/oc-pkg-" + name;
  fs.mkdirSync(work, { recursive: true });
  const deb = work + "/" + name + ".deb";
  console.log("Mengunduh " + REPO + "/" + entry.filename);
  const res = await fetch(REPO + "/" + entry.filename);
  if (!res.ok) throw new Error("HTTP " + res.status);
  await Bun.write(deb, await res.arrayBuffer());

  const u8 = new Uint8Array(await Bun.file(deb).arrayBuffer());
  if (dec.decode(u8.subarray(0, 8)) !== "!<arch>\n") throw new Error("Arsip .deb tidak valid");
  let apos = 8, tarName = null, tarBytes = null;
  while (apos + 60 <= u8.length) {
    const h = dec.decode(u8.subarray(apos, apos + 60));
    if (h.slice(58, 60) !== "`\n") break;
    const member = h.slice(0, 16).trim().replace(/\/$/, "");
    const size = parseInt(h.slice(48, 58).trim(), 10);
    const start = apos + 60;
    if (isNaN(size) || start + size > u8.length) break;
    if (member.startsWith("data.tar")) {
      tarName = member;
      tarBytes = u8.slice(start, start + size);
    }
    apos = start + size + (size % 2);
  }
  if (!tarBytes) throw new Error("data.tar tidak ditemukan");

  console.log("Mengekstrak " + name + " (" + tarName + ") …");
  let rawTar;
  if (tarName.endsWith(".xz")) {
    const tarPath = work + "/" + tarName;
    await Bun.write(tarPath, tarBytes);
    const p = Bun.spawnSync([XZ, "-dc", tarPath], { env: process.env });
    if (p.exitCode !== 0) throw new Error("xz: " + dec.decode(p.stderr || p.stdout).trim());
    rawTar = p.stdout;
  } else if (tarName.endsWith(".gz")) {
    rawTar = new Uint8Array(zlib.gunzipSync(tarBytes));
  } else if (tarName.endsWith(".zst")) {
    rawTar = new Uint8Array(zlib.zstdDecompressSync(tarBytes));
  } else {
    rawTar = tarBytes;
  }
  if (!extractTar(rawTar, PREFIX)) throw new Error("gagal membaca isi tar");

  const marker = PREFIX + "/.installed";
  fs.mkdirSync(marker, { recursive: true });
  fs.writeFileSync(marker + "/" + name, entry.filename);
  console.log("OK: " + name + " terpasang di " + PREFIX + "/bin");
}

/** Restores the shell wrapper for git after any pkg install that overwrites bin/git. */
function ensureGitWrapper() {
  const bin = PREFIX + "/bin/git";
  const libexec = PREFIX + "/libexec";
  if (!fs.existsSync(bin)) return;
  const head = fs.readFileSync(bin).subarray(0, 4);
  if (!(head[0] === 0x7f && head[1] === 0x45)) return; // already wrapper
  fs.mkdirSync(libexec, { recursive: true });
  const real = libexec + "/git-bin";
  fs.copyFileSync(bin, real);
  fs.chmodSync(real, 0o755);
  fs.unlinkSync(bin);
  const link = libexec + "/git";
  try { fs.unlinkSync(link); } catch (e) {}
  fs.symlinkSync("git-bin", link);
  const wrapper = `#!/system/bin/sh
P="\${PREFIX:-${PREFIX}}"
export GIT_EXEC_PATH="$P/libexec/git-core"
export GIT_CONFIG_SYSTEM="$P/etc/gitconfig"
export GIT_TEMPLATE_DIR="$P/share/git-core/templates"
export GIT_HTML_PATH="$P/share/doc/git"
export GIT_MAN_PATH="$P/share/man"
export GIT_INFO_PATH="$P/share/info"
export GIT_ATTR_NOSYSTEM=1
export GIT_SSL_CAINFO="$P/etc/tls/cert.pem"
export SSL_CERT_FILE="$P/etc/tls/cert.pem"
export CURL_CA_BUNDLE="$P/etc/tls/cert.pem"
export TERMINFO="$P/share/terminfo"
exec "$P/libexec/git" "$@"
`;
  fs.writeFileSync(bin, wrapper);
  fs.chmodSync(bin, 0o755);
  console.log("OK: wrapper git dipulihkan di " + bin);
}

async function main() {
  console.log("Membaca index repo Termux…");
  const res = await fetch(INDEX_URL);
  if (!res.ok) throw new Error("Gagal mengambil index repo: HTTP " + res.status);
  const text = dec.decode(Bun.gunzipSync(new Uint8Array(await res.arrayBuffer())));
  const index = parseIndex(text);
  const order = resolveOrder(index, names);
  for (const name of order) await installOne(index, name);
  ensureGitWrapper();
  console.log("Selesai.");
}
main().catch(e => { console.error("pkg: " + e.message); process.exit(1); });
