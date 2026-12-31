# Https and reverse proxies

The map works over plain http, but give it https. Browsers then use HTTP/2, which loads the map faster from far away and lets people open any number of map tabs. With plain http the seventh tab waits for ever. Safari also runs the map several times slower without https.

There are three ways. Pick the first one that you can use.

After any change to `web.yml`, `/prettymap reload` is enough. The map moves to its new address at once. If that does not work, it stays at the old one and says why.

With any of them, set `link` in `web.yml` to the address that visitors use. Without it, the [pictures that chats show](using.md#links-to-a-place) may not be found: the map then names the address at which the web server in front asked for it. Chats keep what they saw for a while, so try it with a link that is new to them, such as `https://map.example.com/?try=1`.

## Cloudflare

For servers whose website is on Cloudflare already, also when your host runs nothing but Minecraft for you.

1. In Cloudflare, under SSL/TLS, Origin Server, create a certificate for `map.example.com`. Save its two parts next to your server as `map-cert.pem` and `map-key.pem`.
2. Name them in `web.yml`:

   ```yaml
   certificate: map-cert.pem
   certificate-key: map-key.pem
   ```

3. Under DNS, add `map` with the address of your server, and leave the proxy on.
4. Under Rules, Origin Rules, send `map.example.com` to the port of the map, 8110.
5. Under SSL/TLS, set the encryption to Full (strict).

6. Under Caching, Cache Rules, create a rule, so that Cloudflare keeps copies of the map's files. They then come from near the visitor, and your server sends out less. Edit the expression:

   ```
   (http.host eq "map.example.com" and (starts_with(http.request.uri.path, "/data/") or starts_with(http.request.uri.path, "/page/")))
   ```

   Choose "Eligible for cache", and as Edge TTL "Use cache-control header if present, bypass cache if not". Put the rule last.

What changes on the map still shows up at once: a new version of a file has a new address. Markers, and where players are, never come from a copy.

### Who visits

The [API](api.md#limits-and-errors) counts how often each visitor asks. To tell visitors apart behind Cloudflare, write all ranges from [cloudflare.com/ips](https://www.cloudflare.com/ips/) into `web.yml`:

```yaml
trusted-proxies:
  - 173.245.48.0/20
  - 2400:cb00::/32
  # and all the others
```

## Caddy

For a computer on which you can run other programs. Caddy gets and renews the certificate by itself. This is the whole `Caddyfile`:

```
map.example.com {
	reverse_proxy h2c://127.0.0.1:8110
}
```

Set `address: 127.0.0.1` in `web.yml`, so that nobody gets past Caddy. If Caddy runs on another computer, protect the way between the two.

The map can also live in a folder of a website:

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

The last line tells the map who asks, for the limits of its [API](api.md#limits-and-errors). With Cloudflare in front of nginx, write `$proxy_add_x_forwarded_for` instead of `$remote_addr`, and [name Cloudflare](#who-visits) in `web.yml`.

nginx has to allow HTTP/2 for its visitors: `http2 on;` next to `listen 443 ssl;`.

## A certificate of your own

Without anything in front, name the files of your certificate in `web.yml`, such as those that certbot makes:

```yaml
certificate: /etc/letsencrypt/live/map.example.com/fullchain.pem
certificate-key: /etc/letsencrypt/live/map.example.com/privkey.pem
```

The Minecraft server has to be allowed to read both. A renewed certificate is taken within an hour, without a restart. Who comes to the port with plain http is sent on to https.
