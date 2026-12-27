# CampusLinx preview game relay

The included Node process pairs game sockets for friends on different networks. The preview can already host on a shared Wi-Fi network or hotspot without this process. Internet rooms require your own running server. Nothing in this package registers a domain, changes a firewall, starts a public tunnel or sends an invite by itself.

## Test locally

Use Node.js 24 and OpenSSL. No npm install is needed. Run the following in the extracted folder.

```sh
node test.mjs
```

The test binds to 127.0.0.1 on a random port, creates a one-day localhost certificate in a temporary folder, trusts it inside the test client and deletes the temporary files. Set the OPENSSL environment variable to the executable path if needed. The test covers both directions of a stream, 14 simultaneous guests, a full room, duplicate host, invalid room and host departure. It makes no external connections.

## Prepare your server

1. Choose a dedicated hostname such as `play.example.org` and point it at your own server. Use the actual hostname in the app. Use a certificate for this name that the Android devices already trust. Keep its private key on your server.
2. The app connects to **raw TCP on port 443**. The relay performs TLS itself. An HTTP reverse proxy, WebSocket endpoint or ordinary web CDN will not carry this protocol. With an existing proxy, use TCP passthrough to the loopback listener on 8443. Preserve the original TLS stream. All sockets in a room must reach the same process.
3. For a manual loopback listener, supply the PEM paths in the environment. The defaults are BIND=127.0.0.1 and PORT=8443.

```sh
TLS_CERT=/etc/campuslinx-relay/fullchain.pem \
TLS_KEY=/etc/campuslinx-relay/privkey.pem \
node relay.mjs
```

4. For a dedicated Linux server with systemd credential support, the included service is an alternative to the manual listener. It listens directly on all IPv4 interfaces on TCP 443 when started. Confirm the port is free, review access controls and check that Node is installed at `/usr/bin/node`. Install your PEM files separately at the two paths shown above with restricted permissions. The commands below are for a future deployment on your own server.

```sh
sudo install -d -m 755 /opt/campuslinx-relay
sudo install -m 644 relay.mjs /opt/campuslinx-relay/relay.mjs
sudo install -m 644 campuslinx-relay.service /etc/systemd/system/campuslinx-relay.service
sudo systemctl daemon-reload
sudo systemctl enable --now campuslinx-relay.service
sudo systemctl status campuslinx-relay.service
```

Allow TCP 443 to that host for your players. Restart the service after certificate renewal. Restarts disconnect live rooms. Stop the listener with `sudo systemctl disable --now campuslinx-relay.service`.

## Host and join

- Both players open the same game and mode in the CampusLinx preview. In Spirit Arena, each player needs a collected boss for a friend match.
- The host chooses **Host → Internet** and enters the trusted hostname once. Use the name alone without a scheme, path or port. The preview remembers it on the phone. When building from the Android project you can prefill this field with `-PgameRelayHost=play.example.org`.
- In person, the guest chooses **Join → Scan QR**. A remote guest copies the full invite sent via **Share invite** and chooses **Join → Paste invite**. Check the relay domain before confirming. Only send invites to the intended participants.
- The host must keep the game running. If a room closes, create a new room and send a fresh invite. The same Wi-Fi option needs a local IPv4 network that allows devices to reach each other. Shared Wi-Fi traffic is unencrypted. A LAN invite cannot bridge different networks.

## Scope and limits

The host phone runs the match. The server pairs two inbound TLS streams per guest and has no arbitrary outbound destination feature. It can see the game traffic and peer addresses. It does not require portal credentials, Firebase keys or student records. Rooms live in memory. The relay has no account system, billing controls or built-in per-user quotas. Anyone able to reach it can request a room. For a private preview, restrict server access and watch bandwidth and connection counts.

The server caps a room at 14 guests plus the host. Each game may have a smaller cap. The process has limits of 512 rooms, 2,048 sockets and 128 TLS sockets per source address. A proxy that hides source addresses can make all users share that last limit. Unpaired idle rooms expire after about 30 minutes. A stream closes after 45 seconds without traffic, two hours of play or an over-limit burst above 2 MiB per second in one direction. The app has shorter timeouts if a game stops responding.

These are configuration limits. No public-scale capacity is certified. This relay is separate from sign-in, academics, friends and weekly raids.
