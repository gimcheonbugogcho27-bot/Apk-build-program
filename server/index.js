// APK 만들기 중계 서버
// - 앱은 이 서버에만 요청을 보냅니다. GitHub 토큰은 서버 환경변수(GITHUB_TOKEN)에만 있습니다.
// - 요청은 앱 암호(APP_PASSWORD)가 맞아야 처리합니다.
const http = require("http");
const crypto = require("crypto");

const OWNER = process.env.GITHUB_OWNER || "gimcheonbugogcho27-bot";
const REPO = process.env.GITHUB_REPO || "Apk-build-program";
const WORKFLOW = "build-apk.yml";
const GH_TOKEN = process.env.GITHUB_TOKEN || "";
const APP_PASSWORD = process.env.APP_PASSWORD || "";
const PORT = process.env.PORT || 10000;

const API = `https://api.github.com/repos/${OWNER}/${REPO}`;

function ghHeaders() {
  return {
    Authorization: `Bearer ${GH_TOKEN}`,
    Accept: "application/vnd.github+json",
    "X-GitHub-Api-Version": "2022-11-28",
    "User-Agent": "apk-maker-relay",
    "Content-Type": "application/json",
  };
}

function send(res, code, obj) {
  res.writeHead(code, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Headers": "Content-Type, X-App-Password",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  });
  res.end(JSON.stringify(obj));
}

function passwordOk(req) {
  if (!APP_PASSWORD) return false;
  const given = String(req.headers["x-app-password"] || "");
  const a = Buffer.from(given);
  const b = Buffer.from(APP_PASSWORD);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let data = "";
    req.on("data", (c) => {
      data += c;
      if (data.length > 60000) reject(new Error("요청이 너무 큽니다."));
    });
    req.on("end", () => resolve(data));
    req.on("error", reject);
  });
}

function validUrl(u) {
  try {
    const p = new URL(u);
    return (p.protocol === "https:" || p.protocol === "http:") && p.hostname.length > 0 && u.length <= 2000;
  } catch (_) {
    return false;
  }
}

async function latestRun() {
  const r = await fetch(`${API}/actions/workflows/${WORKFLOW}/runs?per_page=1`, { headers: ghHeaders() });
  if (!r.ok) return null;
  const j = await r.json();
  return (j.workflow_runs && j.workflow_runs[0]) || null;
}

async function latestDownloads() {
  const r = await fetch(`${API}/releases/latest`, { headers: ghHeaders() });
  if (!r.ok) return null;
  const j = await r.json();
  const assets = j.assets || [];
  const find = (ext) => {
    const a = assets.find((x) => String(x.name).toLowerCase().endsWith(ext));
    return a ? a.browser_download_url : null;
  };
  return { page: j.html_url, apk: find(".apk"), exe: find(".exe") };
}

const server = http.createServer(async (req, res) => {
  if (req.method === "OPTIONS") return send(res, 204, {});

  if (req.url === "/health") return send(res, 200, { ok: true });

  if (!GH_TOKEN || !APP_PASSWORD) {
    return send(res, 500, { error: "서버 설정이 끝나지 않았습니다 (GITHUB_TOKEN, APP_PASSWORD)." });
  }

  if (!passwordOk(req)) return send(res, 401, { error: "암호가 맞지 않습니다." });

  try {
    if (req.method === "POST" && req.url === "/api/build") {
      const body = JSON.parse((await readBody(req)) || "{}");
      const url = String(body.url || "").trim();
      const name = String(body.app_name || "").trim().slice(0, 40) || "웹앱";
      const icon = String(body.icon_b64 || "");
      if (icon.length > 40000) return send(res, 400, { error: "아이콘 이미지가 너무 큽니다." });
      if (!validUrl(url)) return send(res, 400, { error: "https:// 로 시작하는 주소를 입력하세요." });

      const r = await fetch(`${API}/actions/workflows/${WORKFLOW}/dispatches`, {
        method: "POST",
        headers: ghHeaders(),
        body: JSON.stringify({ ref: "main", inputs: { url, app_name: name, icon_b64: icon } }),
      });
      if (r.status !== 204) {
        return send(res, 502, { error: `GitHub 빌드 요청 실패 (${r.status})` });
      }
      return send(res, 202, { ok: true, message: "빌드를 시작했습니다. 2~3분 뒤 상태를 확인하세요." });
    }

    if (req.method === "GET" && req.url === "/api/status") {
      const run = await latestRun();
      if (!run) return send(res, 200, { state: "none" });
      if (run.status !== "completed") {
        return send(res, 200, { state: "running", status: run.status, run_url: run.html_url });
      }
      if (run.conclusion !== "success") {
        return send(res, 200, { state: "failed", conclusion: run.conclusion, run_url: run.html_url });
      }
      const dl = await latestDownloads();
      if (!dl || (!dl.apk && !dl.exe)) {
        return send(res, 200, { state: "failed", conclusion: "no_asset", run_url: run.html_url });
      }
      return send(res, 200, { state: "done", apk: dl.apk, exe: dl.exe, page: dl.page });
    }

    return send(res, 404, { error: "없는 주소입니다." });
  } catch (e) {
    return send(res, 500, { error: "서버 오류: " + e.message });
  }
});

server.listen(PORT, () => console.log(`relay listening on ${PORT}`));
