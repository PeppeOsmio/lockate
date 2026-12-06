# Invites

[← Architecture](../architecture.md)

An invite moves the group key from a member's phone to a new one, through a server that must not
learn it. It is a link holding a secret: whoever pastes it into Lockate or scans its QR gets in, at
any time within its lifetime, whether or not the inviter's phone is online.

Status: designed, not built yet ([Roadmap](../roadmap.md)).

## Why a link

**A secret nobody can guess.** The link carries 32 random bytes. Nobody can guess them, so a plain
encrypted payload is enough: no password-authenticated exchange, no round trips between the two
phones, and the inviter's phone can be off by the time the invitee uses the link. The price is
that the link is the key to the group: its safety is the safety of the channel it is sent through,
and the invite screen says so. Shown as a QR in person, it is as safe as the people in the room.
At about 43 characters it is meant to be copied, pasted or scanned, not read out or typed.

**Why not a public-key directory** (Olm/X3DH, as in Matrix). The server would hand out the
members' public keys, so it could hand out its own and read the group key, unless members verify
each other out of band, which is an in-person step anyway. It would also need an identity per
phone across groups, which lets the server link a person's groups; a person is a different member
in each group ([Groups and authentication](groups-and-auth.md)).

## The link

`lockate://join?server=<server address>#<secret>`

**The secret** is 32 random bytes the inviter's phone draws for this invite, written in base64url
(letters, digits, `-` and `_`, so it fits in a link): about 43 characters. It is the only thing
that matters in the link: whoever has it can join, nobody can guess it. The server address tells
the invitee's phone which server the group is on.

**It points at the app, not at a website.** `lockate://` is the app's own scheme, so no website is
involved and nothing loads when the link is used: the app reads it from the clipboard or from the
QR. The secret sits after the `#` (the fragment), the part of a link that is never sent to a server
even when the link ends up in a browser.

**Two values from one secret.** The invitee's phone has to ask the server for the invite, and then
decrypt it. It can't use the secret for both: to ask, it would have to send the secret, and then
the server could decrypt. So both phones turn the secret into two different values:

| Value | What it is for | Who sees it |
|---|---|---|
| `lookupId` | The name the invite is stored under on the server, like a locker number. | The server |
| `payloadKey` | The key that encrypts the invite's content (the group key and the rest). | Only the two phones |

Both come from HKDF-SHA256, a standard function that turns a secret into new keys:
`lookupId = HKDF(secret, "lockate-link-invite-id")` and
`payloadKey = HKDF(secret, "lockate-link-invite-payload")`, 32 bytes each. The label (the second
argument) makes the two results unrelated, and HKDF works one way: from the secret you get both
values, but from `lookupId` you can get back neither the secret nor `payloadKey`. So the server,
which knows `lookupId`, can find the locker but can't open what is inside.

An example: the inviter's phone draws the secret, derives `lookupId` and `payloadKey`, encrypts the
group key with `payloadKey` and stores it on the server under `lookupId`. The invitee's phone reads
the secret from the link, derives the same two values (same secret, same labels, same results),
asks the server for what is stored under `lookupId` and decrypts it with `payloadKey`.

The link carries no API key: it is shared through chats, where the key would spread. An invitee
whose phone doesn't have the server yet adds it and asks for the key, as for any server.

## The payload

AES-256-GCM with `payloadKey`, AAD `lockate-link-invite-v1|lookupId`, at a fixed size like every
other field:

| Part | Bytes |
|---|---|
| Group id | 16 |
| Group key | 32 |
| Join token | 32 |
| Group name, padded as in [Encryption](encryption.md) | 128 |
| Inviter's member name, padded the same | 128 |

336 bytes of plaintext, 352 of ciphertext. The two names let the invitee see "Join *Family*,
invited by *Anna*?" before joining.

## The flow

```mermaid
sequenceDiagram
    participant I as Inviter
    participant S as Server
    participant J as Invitee

    I->>I: secret, join token, encrypted payload
    I->>S: POST /anonymous-groups/{id}/link-invites (lookupId, payload, lifetime)
    I-->>J: the link, pasted in any chat or shown as a QR
    J->>S: GET /link-invites/{lookupId} → payload
    J->>J: decrypt {groupId, groupKey, joinToken, names}, confirm
    J->>S: POST /anonymous-groups/{id}/members/join (join token)
```

1. The inviter's phone draws the secret and the join token, encrypts the payload and calls
   🔒 `POST /anonymous-groups/{id}/link-invites` with `lookupId`, the payload, its IV and the
   lifetime: 1 hour, 24 hours (the default) or 7 days. It shares the link and is done.
2. The invitee pastes the link into Lockate or scans its QR, and the phone calls
   `GET /link-invites/{lookupId}`: the payload, or 404 when it doesn't exist, has expired, was used
   or was revoked. The phone decrypts it and asks for confirmation.
3. The invitee calls `POST /anonymous-groups/{id}/members/join` with the join token. The token
   works once; using it also deletes the invite.
4. Until then any member can see the group's open invites
   (🔒 `GET /anonymous-groups/{id}/link-invites`: who made each and when it expires) and revoke one
   (🔒 `DELETE /anonymous-groups/{id}/link-invites/{lookupId}`). The secret isn't kept on the
   phone, so a link can't be shown again: to share again, make a new one.

A link lets one person in. The `GET` doesn't use it up, so pasting it twice does no harm; only the
join does.

## Sharing the link

- **In a chat**: Share sends a short message with the link ("Join my group on Lockate:
  lockate://join?…"). Chat apps make only `http(s)` links tappable, so the invitee long-presses the
  message, copies it and taps Paste in Lockate. The app finds the link inside whatever text was
  copied.
- **In person**: the QR holds the same link, scanned with Scan QR code in the app.

**Choosing the server**: a server already saved (matched by its normalized address) becomes the one
in use, with its own API key; one not saved yet opens Add server with the address filled in, and
the join goes on once it is added.

**Why not an `https` page on the server.** A page at `https://<server>/join#<secret>` would make
the link tappable, but to hand the secret to the app the page needs a script that reads the
fragment, and the server writes that script: a hostile server could serve one that sends the secret
back, and read the group key. The app never runs code that comes from the server, and invites keep
it that way.

### Tappable links: the join page

`join.lockate.org` is the project's own domain for invites, served as static files by GitHub Pages
(`join_page/`, deployed by `.github/workflows/deploy-join-page.yml`). A tappable link is
`https://join.lockate.org/#server=<server address>&s=<secret>`; both values sit in the fragment, so
not even this domain learns which server a group is on, let alone the secret.

- **The app declares the host** with a verified Android App Link (`autoVerify`), and the domain
  proves it back with `/.well-known/assetlinks.json`: the app's package name and the SHA-256
  fingerprint of its release signing certificate (the staging flavor needs its own entry). Tapping
  the link in a chat then opens Lockate directly and no page loads.
- **Phones without the app** get `index.html`: a static page with no script and no external
  resource, saying to install Lockate and open the link again, and where to paste the address if the
  app is already there. Whoever publishes the page is whoever publishes the app, so it adds nobody
  to trust, and without a script it can't read the fragment.
- **If the domain is lost**, `lockate://` links and the QR keep working, since the app reads the
  secret by itself: only the one-tap opening is gone.
- **Why a subdomain of its own.** A script added to the commercial site (analytics, a banner) could
  read the fragment of a link opened there. Invites live on a host that serves nothing else.

## Screens

- **Invite**: "Create link" with the lifetime, then the link's QR (`QrCode`, black on white), Share
  (Android's share sheet) and Copy, and the reminder that whoever gets the link gets in. The
  inviter can leave the screen at once. Below, the group's open invites with their expiry and
  Revoke.
- **Join a group**: Paste link and Scan QR code. A link lands on a confirmation ("Join *Family*,
  invited by *Anna*?") with the member name to use, then one short wait while the phone joins.
  Errors: the link has expired, was already used or was revoked.
- **Members**: "joined through Anna's link" next to a member who joined through a link, so an
  unexpected one stands out and an admin can remove them.

## Server side

The backend keeps the invites in Redis, with the invite's lifetime as TTL:
`link-invite:{lookupId}` (group, inviter member, payload, IV, expiry), `link-invites:{groupId}` (the
group's open invites) and `invite-join:{groupId}:{tokenHash}`, consumed by the join. It stores only
opaque blobs and SHA-256 hashes of the tokens. The server learns that a member made an invite,
when, and when it was used; never the key or the names. Since `lookupId` is 256 bits, `GET` needs
no rate limit against guessing.
