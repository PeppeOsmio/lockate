# Invites

[← Architecture](../architecture.md)

An invite moves the group key from a member's phone to a new one, through a server that must not
learn it. It is a link holding a secret: whoever taps it, pastes it into Lockate or scans its QR
gets in, at any time within the hour it lasts, whether or not the inviter's phone is online.

## Why a link

**A secret nobody can guess.** The link carries 32 random bytes. Nobody can guess them, so a plain
encrypted payload is enough: no password-authenticated exchange, no round trips between the two
phones, and the inviter's phone can be off by the time the invitee uses the link. The price is
that the link is the key to the group: its safety is the safety of the channel it is sent through,
and the invite screen says so. Shown as a QR in person, it is as safe as the people in the room.
It is meant to be tapped, pasted or scanned, not read out or typed.

**Why not a public-key directory** (Olm/X3DH, as in Matrix). The server would hand out the
members' public keys, so it could hand out its own and read the group key, unless members verify
each other out of band, which is an in-person step anyway. It would also need an identity per
phone across groups, which lets the server link a person's groups; a person is a different member
in each group ([Groups and authentication](groups-and-auth.md)).

## The link

`https://join.lockate.org/#server=<server address>&s=<secret>`

**The secret** is 32 random bytes the inviter's phone draws for this invite, written in base64url
(letters, digits, `-` and `_`, so it fits in a link): about 43 characters. It is the only thing
that matters in the link: whoever has it can join, nobody can guess it. The server address tells
the invitee's phone which server the group is on.

**Everything after the `#`.** The part of a link after `#` (the fragment) stays on the device that
opens it: browsers and apps never send it to a server, and neither does a chat app fetching the link
to show a preview. Both values sit there, so `join.lockate.org` learns neither the secret nor which
server the group is on. The app reads the link by itself, so the same link works tapped, pasted or
scanned.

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

The link carries no API key: it is shared through chats, where the key would spread. Reading an
invite needs none, so an invitee whose phone doesn't have the server yet still sees what they are
invited to; joining does, so they add the server with its key, as for any server.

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
    I->>S: POST /anonymous-groups/{id}/link-invites (lookupId, payload)
    I-->>J: the link, through any chat or as a QR
    J->>S: GET /link-invites/{lookupId} → payload
    J->>J: decrypt {groupId, groupKey, joinToken, names}, confirm
    J->>S: POST /anonymous-groups/{id}/members/join (join token)
```

1. The inviter's phone draws the secret and the join token, encrypts the payload and calls
   🔒 `POST /anonymous-groups/{id}/link-invites` with `lookupId`, the join token, the payload and
   its IV. The invite lasts one hour. A `lookupId` already in use is a 409 that leaves the existing
   invite untouched, so nobody can overwrite another invite. The phone shares the link and is done.
2. The invitee taps the link, pastes it into Lockate or scans its QR, and the phone calls
   `GET /link-invites/{lookupId}`: the payload, or 404 when it doesn't exist, has expired, was used
   or was revoked. The phone decrypts it and asks for confirmation.
3. The invitee calls `POST /anonymous-groups/{id}/members/join` with the join token. The token
   works once; using it also deletes the invite, and the new member records who made it.
4. Until then any member can see the group's open invites
   (🔒 `GET /anonymous-groups/{id}/link-invites`: who made each and when it expires) and revoke one
   (🔒 `DELETE /anonymous-groups/{id}/link-invites/{lookupId}`). The secret isn't kept on the
   phone, so a link can't be shown again: to share again, make a new one.

A link lets one person in. The `GET` doesn't use it up, so opening it twice does no harm; only the
join does. A link works only while the member who made it is in the group: leaving or being
removed deletes the open invites that member made, so removing a member also cancels their links.

**One hour, ten an hour.** Every invite lasts one hour, with no choice to make: long enough to send
a link and have it opened, short enough that a link forwarded or found later no longer works. A
member can make at most ten invites an hour (429 beyond), revoked ones included, so revoking and
making again can't flood the server, which holds at most ten open invites per member.

**No API key to read an invite.** `GET /link-invites/{lookupId}` is the one endpoint the API key
filter lets through. Without the secret it is useless: `lookupId` can't be guessed and the payload
can't be read, so it gives a stranger nothing, and it lets the invitee see the invite before they
have the server's key.

## Opening the link

- **Tapped in a chat**: the link opens Lockate directly, on the confirmation.
- **Scanned in person**: the QR holds the same link, scanned with Scan QR code in the app, or with
  the phone's camera, which then opens Lockate the same way.
- **Pasted**: Paste link in Lockate takes the link, or a whole copied message with the link in it.
- **On a phone without Lockate**, the link opens a page saying to install it and open the link
  again.

**Choosing the server**: a server already saved (matched by its normalized address) becomes the one
in use, with its own API key; one not saved yet opens Add server with the address filled in, and
the join goes on once it is added.

### join.lockate.org

`join.lockate.org` is the project's own domain for invites, a static site on GitHub Pages:
`join_page/`, published by `.github/workflows/deploy-join-page.yml` whenever it changes on `main`.

- **The app declares the host** with a verified Android App Link (`autoVerify`), and the domain
  proves it back with `/.well-known/assetlinks.json`: the prod package with the SHA-256 fingerprint
  of the release certificate. Android checks it when the app is installed, and from then on a tapped
  link opens Lockate directly and no page loads.
- **Only the prod app is listed.** The staging app is signed with a machine's debug key, which is
  kept with far less care than the release key; listing it would let anyone holding that key ship
  an app that receives the links, and with them the group secret. In staging an invite is opened by
  pasting the link or scanning its QR code.
- **`index.html` is for phones without the app**: a static page with no script and no external
  resource (its icon, `favicon.svg`, comes from the same host), saying to install Lockate and open
  the link again, and where to paste the address if the app is already there. Whoever publishes the page is whoever publishes the app, so it adds nobody
  to trust, and without a script it can't read the fragment.
- **The app doesn't need the domain to join.** It reads the secret from the link itself, so pasting
  and scanning keep working even if the domain is down: only the one-tap opening depends on it.
- **A subdomain of its own.** A script added to a commercial site (analytics, a banner) could read
  the fragment of a link opened there. Invites live on a host that serves nothing else.
- **`.well-known` must be published.** It starts with a dot, and `actions/upload-pages-artifact`
  from v4 on leaves such folders out unless `include-hidden-files: true` is set.

**Why not a page on each Lockate server.** A page at `https://<server>/join#<secret>` would make the
link tappable without a project domain, but to hand the secret to the app the page needs a script
that reads the fragment, and the server writes that script: a hostile server could serve one that
sends the secret back, and read the group key. The app never runs code that comes from the server,
and invites keep it that way.

## Screens

- **Invite**: "Create link", with the group's open invites below it ("Made by you" or by
  whoever made it, with their expiry and Revoke). Creating one shows the link, in a box with the
  secret highlighted, Share and Copy, and "or let them scan it" with the QR (`QrCode`, black on
  white), the expiry and the reminder that whoever gets the link can join. The inviter can leave
  the screen at once; the invite is in the list when they come back.
- **Join a group**: Paste link and Scan QR code. A link lands on a confirmation ("Join *Family*,
  invited by *Anna*?") with the member name to use, then one short wait while the phone joins.
  Errors: the link has expired, was already used or was revoked.
- **Members**: "joined through Anna's link" next to a member who joined through a link, so an
  unexpected one stands out and an admin can remove them.

## Server side

The backend keeps the invites in the `link_invite` table (`InviteRepository`): lookup id, group,
inviter member, SHA-256 of the join token, payload, IV and expiry. Every read leaves out the
invites expired by then, so a link stops working on time; `InviteRetentionJob` deletes them on the
location retention's daily cron, and deleting a group deletes its invites. The join deletes the
invite with its token in one `DELETE … RETURNING`, so two joins with the same token can't both
get in. Each instance counts in memory the invites a member made in the last hour, every attempt
included; since an invite lasts that same hour, the member's open invites in the table are counted
too, so the limit of ten open holds across instances and restarts (two invites made at the same
instant on two instances can pass it by one). Moving the invites from Redis to this table lost the
ones open at that deploy: links shared in the hour before stopped working. It stores only opaque
blobs and SHA-256 hashes of the tokens. The member who joins keeps the id of the member
who invited them ([Groups and authentication](groups-and-auth.md)). The server learns that a member made an invite,
when, and who joined with it; never the key or the names. Since `lookupId` is 256 bits, `GET` needs
no rate limit against guessing.
