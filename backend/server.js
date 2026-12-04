/**
 * ORION AI — Optional Separately Deployable Cloud Veo Backend
 *
 * Security:
 * - All Google Cloud / Vertex AI / Veo credentials stay strictly in server environment variables.
 * - Never embed API keys or service account secrets inside the Android APK.
 *
 * Required Environment Variables (for live Vertex AI Veo rendering):
 *   PORT=8080
 *   GOOGLE_CLOUD_PROJECT=your-gcp-project-id
 *   GOOGLE_CLOUD_LOCATION=us-central1
 *   VEO_MODEL_ID=veo-2.0-generate-001
 *   VERTEX_ACCESS_TOKEN=<short-lived OAuth2 bearer token or Cloud Run metadata token>
 */

const http = require("node:http");
const crypto = require("node:crypto");

const PORT = parseInt(process.env.PORT || "8080", 10);
const GCP_PROJECT = process.env.GOOGLE_CLOUD_PROJECT || "";
const GCP_LOCATION = process.env.GOOGLE_CLOUD_LOCATION || "us-central1";
const VEO_MODEL = process.env.VEO_MODEL_ID || "veo-2.0-generate-001";

const jobs = new Map();

function isVeoConfigured() {
  return Boolean(GCP_PROJECT && process.env.VERTEX_ACCESS_TOKEN);
}

function sendJson(res, statusCode, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    "Content-Type": "application/json",
    "Content-Length": Buffer.byteLength(body),
  });
  res.end(body);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on("data", (chunk) => {
      total += chunk.length;
      if (total > 1024 * 1024) {
        reject(new Error("Payload too large"));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      try {
        const raw = Buffer.concat(chunks).toString("utf8");
        resolve(raw ? JSON.parse(raw) : {});
      } catch (err) {
        reject(new Error("Invalid JSON body"));
      }
    });
    req.on("error", reject);
  });
}

async function dispatchToVertexVeo(job) {
  const endpoint =
    `https://${GCP_LOCATION}-aiplatform.googleapis.com/v1/projects/${encodeURIComponent(GCP_PROJECT)}` +
    `/locations/${encodeURIComponent(GCP_LOCATION)}/publishers/google/models/${encodeURIComponent(VEO_MODEL)}:predictLongRunning`;

  const response = await fetch(endpoint, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${process.env.VERTEX_ACCESS_TOKEN}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      instances: [{ prompt: job.prompt }],
      parameters: {
        aspectRatio: job.aspectRatio,
        sampleCount: 1,
        durationSeconds: 8,
        enhancePrompt: true,
      },
    }),
  });

  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    throw new Error(data.error?.message || `Vertex Veo HTTP ${response.status}`);
  }
  return data.name || "";
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);

  if (req.method === "GET" && url.pathname === "/api/health") {
    return sendJson(res, 200, {
      status: "ok",
      service: "orion-ai-veo-backend",
      veoConfigured: isVeoConfigured(),
      model: VEO_MODEL,
      location: GCP_LOCATION,
    });
  }

  if (req.method === "POST" && url.pathname === "/api/video/generate") {
    try {
      const body = await readJsonBody(req);
      const prompt = typeof body.prompt === "string" ? body.prompt.trim() : "";
      const aspectRatio = ["16:9", "9:16", "1:1"].includes(body.aspectRatio)
        ? body.aspectRatio
        : "16:9";
      const resolution = ["480p", "720p", "1080p"].includes(body.resolution)
        ? body.resolution
        : "720p";

      if (!prompt || prompt.length > 4000) {
        return sendJson(res, 400, { error: "Prompt must be 1 to 4000 characters." });
      }
      if (!isVeoConfigured()) {
        return sendJson(res, 503, {
          error: "Cloud Veo credentials are not configured on this backend. Set GOOGLE_CLOUD_PROJECT and VERTEX_ACCESS_TOKEN.",
        });
      }

      const jobId = `veo_${crypto.randomBytes(6).toString("hex")}`;
      const job = {
        jobId,
        prompt,
        aspectRatio,
        resolution,
        status: "SUBMITTED",
        operationName: "",
        createdAt: new Date().toISOString(),
      };

      const opName = await dispatchToVertexVeo(job);
      job.operationName = opName;
      jobs.set(jobId, job);
      return sendJson(res, 202, job);
    } catch (err) {
      return sendJson(res, 500, { error: err.message || "Failed to dispatch Veo job." });
    }
  }

  if (req.method === "GET" && url.pathname.startsWith("/api/video/jobs/")) {
    const jobId = url.pathname.replace("/api/video/jobs/", "").trim();
    const job = jobs.get(jobId);
    if (!job) {
      return sendJson(res, 404, { error: "Job not found." });
    }
    return sendJson(res, 200, job);
  }

  return sendJson(res, 404, { error: "Not found" });
});

server.listen(PORT, () => {
  console.log(`ORION AI Veo Backend listening on port ${PORT} (veoConfigured=${isVeoConfigured()})`);
});
