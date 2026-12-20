# Coowatch Mobile & Wear OS API Contract

Base prefix: `/api/v1/mobile/`

Source of truth checked against backend repository (`coowatch/backend/`):
- **VERIFIED (Live)**: `backend/apps/accounts/mobile_urls.py`, `backend/apps/accounts/mobile_views.py`, `backend/apps/accounts/auth.py`, `backend/apps/billing/entitlements.py`, `backend/config/api.py`.
- **PROPOSED (Stub / Planned)**: `backend/apps/catalog/mobile_urls.py`, `backend/apps/billing/urls.py`, and `backend/apps/ai_push/urls.py` currently export `urlpatterns = []`. The contracts below define the exact schema implemented by `:core` (`CoowatchApiClient`).

---

## Common Conventions

### Authentication
Authenticated endpoints require the member token issued by `/auth/google` or `/auth/demo`:

```text
Authorization: Bearer <member_token>
```

Tokens are opaque URL-safe strings stored server-side as SHA-256 hashes (`MemberToken`) and expire 30 days after issuance.

### Response Headers
All responses from the Django backend include:
- `X-Request-ID: <uuid>`
- `Cache-Control: private, no-store`

### Error Envelope (VERIFIED)
Produced by `config.api.error_response` for non-2xx API responses:

```json
{
  "code": "AUTHENTICATION_FAILED",
  "message": "Invalid Google ID token",
  "details": {},
  "request_id": "8f1b2c3d-4e5f-6789-abcd-0123456789ab"
}
```

`:core` parses this into `ApiErrorResponse` and throws `CoowatchApiException(statusCode, errorCode, message, requestId)`.

---

## 1. Authentication & Member Profile (VERIFIED — Live)

### `POST /api/v1/mobile/auth/google`
- Auth: None (`AllowAny`)
- Request:
```json
{
  "id_token": "<google-id-token-jwt>",
  "device_id": "pixel-9-pro"
}
```
  - `id_token` (required, string, max 4096)
  - `device_id` (optional, string, max 128, default `""`)
- Response `200 OK`:
```json
{
  "token": "<opaque-bearer-token>",
  "expires_at": "2027-01-19T01:15:00+00:00",
  "user": {
    "id": "11111111-1111-1111-1111-111111111111",
    "name": "Alice"
  }
}
```
- Errors: `401` (`AUTHENTICATION_FAILED`), `403` (disabled account), `400` (validation error).

### `POST /api/v1/mobile/auth/demo`
- Auth: None (`AllowAny`); returns `404` unless backend runs with `DEBUG=True` and `DEMO_LOGIN=True`.
- Request:
```json
{
  "device_id": "emulator-api-36"
}
```
- Response `200 OK`: same shape as `/auth/google`.

### `POST /api/v1/mobile/auth/logout`
- Auth: `Bearer <member_token>` (or session cookie)
- Request: `{}`
- Response `200 OK`:
```json
{
  "ok": true
}
```

### `GET /api/v1/mobile/me`
- Auth: `Bearer <member_token>` (or session cookie)
- Response `200 OK`:
```json
{
  "id": "11111111-1111-1111-1111-111111111111",
  "name": "Alice",
  "entitlements": {
    "subscription": null,
    "purchased_listings": [],
    "purchased_products": [],
    "ai_push_quota": {
      "limit": 20,
      "used": 0,
      "remaining": 20
    }
  }
}
```
- Note: `entitlements.subscription` is currently `null` in `apps/billing/entitlements.py`. When billing is enabled, expected shape is:
```json
{
  "product_id": "coowatch_pass_monthly",
  "status": "active",
  "expires_at": "2027-01-19T01:15:00+00:00",
  "auto_renewing": true,
  "platform": "google_play"
}
```

---

## 2. Catalog (PROPOSED — Backend Stub)

Backend router: `apps/catalog/mobile_urls.py` (currently empty).

### `GET /api/v1/mobile/catalog`
- Auth: `Bearer <member_token>`
- Query params:
  - `q`: optional search query
  - `category`: optional filter (`analog`, `digital`, `health`, `minimal`, `sport`)
  - `cursor`: optional opaque cursor
  - `limit`: optional integer (`1..100`, default `20`)
- Response `200 OK`:
```json
{
  "items": [
    {
      "id": "listing-uuid",
      "slug": "tide-minimal",
      "title": "Tide Minimal",
      "subtitle": "Ultra-clean ocean dial",
      "designer_name": "Studio Coowatch",
      "category": "minimal",
      "preview_url": "https://cdn.example.com/tide/active.png",
      "ambient_preview_url": "https://cdn.example.com/tide/aod.png",
      "version_name": "1.2.0",
      "version_code": 12,
      "wff_version": 2,
      "is_free": false,
      "product_id": "wf_tide_minimal",
      "price_label": "$2.99",
      "entitled": false,
      "tags": ["minimal", "aod", "battery"]
    }
  ],
  "next_cursor": null
}
```

### `GET /api/v1/mobile/catalog/{listing_id}`
- Auth: `Bearer <member_token>`
- Response `200 OK`:
```json
{
  "item": {
    "id": "listing-uuid",
    "slug": "tide-minimal",
    "title": "Tide Minimal",
    "subtitle": "Ultra-clean ocean dial",
    "designer_name": "Studio Coowatch",
    "category": "minimal",
    "preview_url": "https://cdn.example.com/tide/active.png",
    "ambient_preview_url": "https://cdn.example.com/tide/aod.png",
    "version_name": "1.2.0",
    "version_code": 12,
    "wff_version": 2,
    "is_free": false,
    "product_id": "wf_tide_minimal",
    "price_label": "$2.99",
    "entitled": true,
    "tags": ["minimal", "aod"]
  },
  "description": "Designed for Wear OS 6 with Watch Face Format v2.",
  "supported_complications": ["SHORT_TEXT", "RANGED_VALUE"],
  "release_notes": "Improved AOD contrast.",
  "min_sdk": 36,
  "package_name": "com.coowatch.watchface.tide_minimal",
  "updated_at": "2026-12-19T10:00:00+00:00"
}
```

### `GET /api/v1/mobile/catalog/{listing_id}/preview`
- Auth: `Bearer <member_token>`
- Response `200 OK`:
```json
{
  "listing_id": "listing-uuid",
  "active_url": "https://cdn.example.com/tide/active.png",
  "ambient_url": "https://cdn.example.com/tide/aod.png",
  "frames": [
    "https://cdn.example.com/tide/frame_01.png"
  ]
}
```

### `POST /api/v1/mobile/catalog/{listing_id}/download`
- Auth: `Bearer <member_token>`
- Request: `{}`
- Backend verifies entitlement before issuing signed watch face APK URL and Watch Face Push validation token.
- Response `200 OK`:
```json
{
  "download_url": "https://cdn.example.com/signed/tide_minimal_v12.apk?sig=...",
  "validation_token": "wfp-validation-token",
  "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
  "package_name": "com.coowatch.watchface.tide_minimal",
  "version_code": 12,
  "size_bytes": 1843200,
  "expires_at": "2026-12-20T02:15:00+00:00",
  "entitlement_source": "subscription"
}
```
- Note: `:core` `CoowatchApiClient.downloadArtifactBytes(downloadUrl)` strips the `Authorization` header whenever `download_url` points to a different origin than the API base URL.

---

## 3. Billing (PROPOSED — Backend Stub)

Backend router: `apps/billing/urls.py` (currently empty).

### `GET /api/v1/mobile/billing/products`
- Auth: `Bearer <member_token>`
- Response `200 OK`:
```json
{
  "products": [
    {
      "product_id": "coowatch_pass_monthly",
      "type": "subs",
      "title": "Coowatch Pass Monthly",
      "description": "Unlimited catalog watch faces and daily AI custom pushes.",
      "price_label": "$4.99 / mo",
      "period": "P1M",
      "listing_id": null,
      "badge": "Flexible"
    },
    {
      "product_id": "coowatch_pass_yearly",
      "type": "subs",
      "title": "Coowatch Pass Yearly",
      "description": "Save 33% with annual billing.",
      "price_label": "$39.99 / yr",
      "period": "P1Y",
      "listing_id": null,
      "badge": "Best Value"
    }
  ]
}
```

### `POST /api/v1/mobile/billing/verify`
- Auth: `Bearer <member_token>`
- Request:
```json
{
  "purchase_token": "<google-play-purchase-token>",
  "product_id": "coowatch_pass_monthly",
  "type": "subs",
  "package_name": "com.coowatch.push"
}
```
- Response `200 OK`:
```json
{
  "verified": true,
  "entitlements": {
    "subscription": {
      "product_id": "coowatch_pass_monthly",
      "status": "active",
      "expires_at": "2027-01-20T01:15:00+00:00",
      "auto_renewing": true,
      "platform": "google_play"
    },
    "purchased_listings": [],
    "purchased_products": [],
    "ai_push_quota": {
      "limit": 20,
      "used": 0,
      "remaining": 20
    }
  },
  "message": "Subscription verified"
}
```

---

## 4. AI Custom Watch Face Push (PROPOSED — Backend Stub)

Backend router: `apps/ai_push/urls.py` (currently empty). Target latency from backend settings: `AI_PUSH_TARGET_LATENCY_MS = 10000` (10s).

### `POST /api/v1/mobile/ai-push/jobs`
- Auth: `Bearer <member_token>`
- Request:
```json
{
  "prompt": "Minimal twilight ocean horizon with crisp white numerals",
  "theme": "tide",
  "style": "minimal",
  "layout": "digital_center",
  "palette": null,
  "include_complications": false
}
```
- Themes: `tide`, `dusk`, `jade`, `ember`, `ink`.
- Response `201 Created` (or `200 OK`):
```json
{
  "id": "job-uuid",
  "status": "queued",
  "progress": 5,
  "prompt": "Minimal twilight ocean horizon with crisp white numerals",
  "theme": "tide",
  "style": "minimal",
  "preview_url": null,
  "ambient_preview_url": null,
  "download_url": null,
  "validation_token": null,
  "package_name": null,
  "version_code": null,
  "sha256": null,
  "error": null,
  "created_at": "2026-12-20T01:15:00+00:00",
  "updated_at": "2026-12-20T01:15:00+00:00"
}
```

### `GET /api/v1/mobile/ai-push/jobs/{job_id}`
- Auth: `Bearer <member_token>`
- Status values: `queued` | `generating` | `compiling` | `validating` | `ready` | `failed`
- Response `200 OK` (when `ready`):
```json
{
  "id": "job-uuid",
  "status": "ready",
  "progress": 100,
  "prompt": "Minimal twilight ocean horizon with crisp white numerals",
  "theme": "tide",
  "style": "minimal",
  "preview_url": "https://cdn.example.com/ai/job-uuid/active.png",
  "ambient_preview_url": "https://cdn.example.com/ai/job-uuid/aod.png",
  "download_url": "https://cdn.example.com/signed/ai_job_uuid.apk?sig=...",
  "validation_token": "wfp-ai-validation-token",
  "package_name": "com.coowatch.watchface.ai_job_uuid",
  "version_code": 1,
  "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
  "error": null,
  "created_at": "2026-12-20T01:15:00+00:00",
  "updated_at": "2026-12-20T01:15:08+00:00"
}
```

### `GET /api/v1/mobile/ai-push/jobs`
- Auth: `Bearer <member_token>`
- Query params: `cursor`, `limit` (`1..100`, default `20`)
- Response `200 OK`:
```json
{
  "jobs": [],
  "next_cursor": null
}
```

---

## 5. Wear Data Layer Protocol (`WatchFaceSyncProtocol.kt`)

Phone (`:mobile`) and watch (`:wear`) MUST share the same `applicationId` (`com.coowatch.push`).

| Path | Direction | Transport | Payload / Asset |
|---|---|---|---|
| `/coowatch/push/request` | Phone -> Watch | `DataItem` | Asset `"apk"` + metadata keys (`packageName`, `versionCode`, `sha256`, `validationToken`, `listingId`, `displayName`, `source`, `requestedAtEpochMs`) |
| `/coowatch/push/status` | Watch -> Phone | `MessageClient` / `DataItem` | `WatchFacePushStatusPayload` (`status`: `IDLE` \| `RECEIVING` \| `VALIDATING` \| `PUSHING` \| `INSTALLED` \| `FAILED`) |
| `/coowatch/push/active` | Watch -> Phone | `MessageClient` / `DataItem` | `WatchFaceSlotsPayload` |
| `/coowatch/push/slots` | Bidirectional | `MessageClient` / `DataItem` | Query or response with `WatchFaceSlotsPayload` (`slotUsed`, `slotLimit = 1`) |

Rules enforced on both sides:
- Pushed watch face package name must start with `com.coowatch.watchface.`
- SHA-256 digest of APK bytes must match `sha256` before transfer and again on watch before calling `WatchFacePushManager`.
- Watch face push slot cap is `1` (`MAX_PUSH_SLOTS = 1`): pushing a second watch face replaces the existing slot via `updateWatchFace`.
