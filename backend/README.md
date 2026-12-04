# ORION AI — Optional Cloud Veo Video Backend

This lightweight Node.js service is **completely optional** — ORION AI's on-device Video Studio (AI storyboard + keyframes, local photo-to-video, timeline trimming/splitting/reordering, transitions, text overlays, background music mixing, and MP4 export) works standalone without deploying this backend.

Deploy this service separately (for example, on Google Cloud Run) if you want to connect your authorized Google Cloud Vertex AI Veo quota.

## Environment Variables

Set these exclusively on your server (never inside the Android APK):

```bash
export PORT=8080
export GOOGLE_CLOUD_PROJECT="your-gcp-project-id"
export GOOGLE_CLOUD_LOCATION="us-central1"
export VEO_MODEL_ID="veo-2.0-generate-001"
export VERTEX_ACCESS_TOKEN="$(gcloud auth print-access-token)"
```

## Run Locally / Deploy

```bash
cd backend
npm start
```

## Connect from ORION AI Android App

1. Open **Settings** -> **Optional Cloud Veo Video Backend**.
2. Paste your deployed HTTPS base URL (for example, `https://orion-veo-xxxx.run.app`).
3. Tap **Save Backend Endpoint**. ORION AI checks `GET /api/health` and displays live authorization status in Video Studio.
