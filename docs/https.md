# Https and reverse proxies

The map works over plain http, but https is better. Browsers then use HTTP/2, which loads the map faster over long distances and allows any number of open map tabs. Over plain http, the seventh tab never loads. Safari also runs the map several times slower without https.

There are several ways to set it up. Use the first one that works for you.

After any change to `web.yml`, run `/prettymap reload`. The map moves to its new address at once. If that fails, it stays at the old one and tells you why.

Also set `link` in `web.yml` to the address that visitors use. Without it, the map guesses its address from the proxy's request, and the [pictures in chats](using.md#links-to-a-place) can be missing. Chats remember a link for a while, so test with one they have not seen, such as `https://map.example.com/?try=1`.

## Cloudflare

Use this if your domain is already on Cloudflare. It also works if your host only runs Minecraft for you.

1. In Cloudflare, under SSL/TLS, Origin Server, create a certificate for `map.example.com`. Save its two parts in your server's folder as `map-cert.pem` and `map-key.pem`.
2. Name them in `web.yml`:

   ```yaml
   certificate: map-cert.pem
   certificate-key: map-key.pem
   ```

3. Under DNS, add `map` with the address of your server, and leave the proxy on.
4. Under Rules, Origin Rules, send `map.example.com` to the port of the map, 8110.
5. Under SSL/TLS, set the encryption to Full (strict).
6. Under Caching, Cache Rules, create a rule so that Cloudflare caches the map's files. They then load from near the visitor, and your server sends less. Edit the expression:

   ```
   (http.host eq "map.example.com" and (starts_with(http.request.uri.path, "/data/") or starts_with(http.request.uri.path, "/page/")))
   ```

   Choose "Eligible for cache", and as Edge TTL "Use cache-control header if present, bypass cache if not". Put the rule last.

Changes on the map still show at once, because a new version of a file has a new address. Markers and player positions are never cached.

### Who visits

The [API](api.md#limits-and-errors) limits how often each visitor can ask. To tell visitors apart behind Cloudflare, add all ranges from [cloudflare.com/ips](https://www.cloudflare.com/ips/) to `web.yml`:

```yaml
trusted-proxies:
  - 173.245.48.0/20
  - 2400:cb00::/32
  # and all the others
```

## Caddy

Use this if you can run other programs on the computer. Caddy gets and renews the certificate by itself. This is the whole `Caddyfile`:

```
map.example.com {
	reverse_proxy h2c://127.0.0.1:8110
}
```

Set `address: 127.0.0.1` in `web.yml`, so that nobody can bypass Caddy. If Caddy runs on another computer, secure the connection between the two.

To put the map in a subfolder of a website:

```
example.com {
	redir /map /map/
	handle_path /map/* {
		reverse_proxy h2c://127.0.0.1:8110
	}
}
```

## nginx

```nginx
location /map/ {
    proxy_pass http://127.0.0.1:8110/;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
    proxy_set_header X-Forwarded-For $remote_addr;
}
```

The last line tells the map who the visitor is, for the limits of the [API](api.md#limits-and-errors). If Cloudflare is in front of nginx, write `$proxy_add_x_forwarded_for` instead of `$remote_addr`, and [add Cloudflare's addresses](#who-visits) to `web.yml`.

Turn on HTTP/2 for visitors: `http2 on;` next to `listen 443 ssl;`.

## A certificate of your own

Without a proxy, name your certificate files in `web.yml`, for example those from certbot:

```yaml
certificate: /etc/letsencrypt/live/map.example.com/fullchain.pem
certificate-key: /etc/letsencrypt/live/map.example.com/privkey.pem
```

The Minecraft server must be able to read both files. It picks up a renewed certificate within an hour, without a restart. Visitors who open the port with plain http are redirected to https.
