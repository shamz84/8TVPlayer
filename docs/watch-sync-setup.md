# Watch sync: one-time Google setup (app owner)

Watch sync lets TVs signed in to the same Google account share watched status, resume positions, favourite films and shows, and version picks. People using the app only ever see **Settings → App → Watch sync → Set up watch sync**: a code on the TV that they approve on their phone.

The owner creates the Google sign-in client once. The client ID and secret go into the build; they are not user data.

## 1. Create the sign-in client (about 10 minutes)

1. Open <https://console.cloud.google.com/> and select the project behind the existing Drive API key, or create a project called "8TV Player".
2. **APIs & Services → Library**: enable **Google Drive API**. It may already be on.
3. **APIs & Services → OAuth consent screen** (also called "Google Auth Platform → Branding / Audience"):
   - User type: **External**.
   - App name **8TV Player**, plus a support email and a developer contact email.
   - **Data access → Add or remove scopes**: add `.../auth/drive.file`, `openid` and `.../auth/userinfo.email`. All three are non-sensitive. Do not use `drive.appdata`: Google's TV sign-in rejects it with `invalid_scope`.
   - **Audience → Publish app → In production.** This step matters: in "Testing", Google ends every sign-in after 7 days.
4. **APIs & Services → Credentials → Create credentials → OAuth client ID**:
   - Application type: **TVs and Limited Input devices**.
   - Name: 8TV Player TV.
   - Copy the **Client ID** and **Client secret**.

## 2. Add them to the build

Put both values in `local.properties`. That file is git-ignored; never commit it.

```properties
google.oauthClientId=<client id>.apps.googleusercontent.com
google.oauthClientSecret=<client secret>
```

Alternatively, set the environment variables `GOOGLE_OAUTH_CLIENT_ID` and `GOOGLE_OAUTH_CLIENT_SECRET` for the build. A build without them shows "Watch sync is not available in this build."

## 3. What people see

1. Settings → App → **Watch sync** → **Set up watch sync**.
2. The TV shows "On your phone, go to google.com/device and enter this code".
3. On the phone, they choose the Google account and tap **Allow**. Until the app passes Google's basic verification, Google may show an "unverified app" warning first; they tap **Advanced → Go to 8TV Player**.
4. The TV shows "Signed in as …" and syncs straight away, then every 5 minutes while open, and once more on leaving the app.
5. Every other TV in the home does the same once, with the same Google account.

## Notes

- **Access:** with `drive.file` the app only sees files it created itself, kept in an "8TV Player" folder in that account's Drive. It can't see or change any other Drive files.
- **What's stored:** one small file per playlist, named from a hash of the playlist's source. TVs on the same playlist share a list; the playlist link itself never leaves the TV. The file holds title keys, positions, watched flags, version ids and timestamps.
- **Signing out:** "Sign out" forgets the account on that TV only; the lists stay in the account. Revoking 8TV Player at <https://myaccount.google.com/permissions> signs out every TV the next time it syncs.
- **Verification:** Google's basic verification (app name, logo, privacy policy URL) removes the "unverified app" warning. Because the app only asks for non-sensitive scopes, no security review is needed.
