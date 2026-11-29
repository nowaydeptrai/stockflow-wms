# Authentication flow

1. Login checks the peer’s rate limit and locks the matching account row. It compares the BCrypt hash and checks status, soft deletion and lock expiry. A failure returns generic HTTP 401. For active accounts, failed attempts are counted and reaching the limit locks the account and revokes its refresh families. A successful login resets the counter and opens a separate refresh family.
2. Login returns a signed access token and a 256-bit opaque refresh token. PostgreSQL stores the SHA-256 digest of the refresh token. The family expires seven days after login.
3. Refresh finds the account using the incoming token digest, locks the account row, then reloads the refresh token. In one transaction it marks the old row as rotated and inserts a new token carrying the same family ID and expiry. Rotation is refused in the final second of the family lifetime to allow the replacement row to be created strictly before expiry.
4. Reuse of a rotated token before family expiry revokes the current token in that family and appends an audit event before returning HTTP 401. This also invalidates the family’s access tokens. The client must serialize refresh calls. If a committed refresh response is lost, replaying the old token requires a fresh login.
5. Logout revokes the current family. Logout-all revokes all families. Password change checks the current credential, validates the new one, then changes its BCrypt hash. PostgreSQL advances the security version and ends all families in the same transaction. Sign in again using the new password.

The account lock serializes rotation, family revocation and credential changes. A partial unique index also enforces at most one unrevoked token per family. Expired and revoked rows remain as history. Phase 3.2 does not schedule cleanup.

Phase 3.3 loads effective database authorities as part of bearer session validation. Login, refresh and `/me` return current permissions and active warehouse scope. Permission and warehouse-assignment changes take effect on subsequent requests after commit.
