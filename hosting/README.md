# GamingVault Firebase Hosting (App Links + Redirect Page)

This folder hosts:
- `/.well-known/assetlinks.json` — Android App Links verification for `com.hilgaming.vault`
- `/app/article/<id>` — Branded GamingVault redirect & download page (with **Open in GamingVault**, **Download & Install**, and optional **Read on hilgaming.online**)
- `/` — Branded GamingVault landing page

Your default free Firebase Hosting URL for this project (`gen-lang-client-0543998933`) is:
- `https://gen-lang-client-0543998933.web.app`

---

## 1. Set your download link (optional before Play Store launch)

If you already host a testing APK somewhere (for example on GitHub Releases, Google Drive direct link, or your site), replace `DOWNLOAD_URL` in both:
- `public/index.html`
- `public/app/article/index.html`

Otherwise leave the default Google Play URL until you publish.

---

## 2. Deploy to Firebase Hosting (free Spark plan)

From a terminal with Node.js installed:

```bash
npm install -g firebase-tools
firebase login
cd hosting
firebase deploy --only hosting
```

---

## 3. Verify App Links are live

1. Open in a browser and confirm you see raw JSON (no 404, no redirect):
   - `https://gen-lang-client-0543998933.web.app/.well-known/assetlinks.json`
2. Open Google's Digital Asset Links tester:
   - `https://digitalassetlinks.googleapis.com/v1/statements:list?source.web.site=https://gen-lang-client-0543998933.web.app&relation=delegate_permission/common.handle_all_urls`
3. Test the redirect page in a phone browser:
   - `https://gen-lang-client-0543998933.web.app/app/article/test-post`

---

## 4. When you publish to Google Play later

`public/.well-known/assetlinks.json` is pre-filled with your **debug/testing keystore** SHA-256 fingerprint:

```
02:A7:DB:D5:0F:BE:DA:1D:85:04:97:93:33:3C:0E:1B:17:9C:5B:C1:DE:42:AD:DD:A1:B6:6F:EC:A3:98:00:42
```

When you upload to Google Play, copy your **Play App Signing** SHA-256 fingerprint from:
**Google Play Console → Test and release → App integrity → App signing**

Add it as a second entry inside `sha256_cert_fingerprints` in `public/.well-known/assetlinks.json` and run `firebase deploy --only hosting` again.

---

## 5. Final step: switch the app's Share link

Once `firebase deploy --only hosting` succeeds, reply with your live Hosting URL (for example `https://gen-lang-client-0543998933.web.app`) and we will update GamingVault's Share button and `AndroidManifest.xml` to use it as a verified HTTPS App Link.
