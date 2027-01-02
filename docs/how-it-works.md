# How it works

## Finding and drawing changes

- One thread for all worlds checks the loaded chunks in the server's memory five times a second. It finds every change, whether it came from players, commands, water, fire or other plugins. It redraws only what the change affects, and open pages get only the difference. A new block shows in less than a second.
- While nobody has the map open, it checks every 5 seconds, and a change waits half a minute (`wait-while-nobody-looks`) for others in the same place. Once somebody opens the map, waiting changes show within moments. Until then, heights for plugins and websites and the pictures below links can be that old.
- Every 5 seconds the same thread also checks which chunks the server has saved. That finds what was built while the map was off.
- Once nothing is left to draw, the list of what is drawn is saved every 5 minutes, and less often in very large worlds: every 25 minutes with 196,608 x 98,304 blocks. Changes still show within seconds, and nothing is lost if the server is killed.
- While drawing pauses to stay within `core-percent`, these checks continue. Changes never wait for new land. New land waits for them.
- On servers that store chunks differently from Paper 26.2 to 26.4.1, the map uses Bukkit's events and copies of chunks instead. Changes by commands and some plugins then take longer to show.

## Load on the server

- Only with `core-percent` above 100, other threads read the saved chunks of new land, and several build it at once: two with 200, three with 400, seven with 1000, but always fewer than the computer has cores. Their work counts towards the limit. Each building thread needs about 100 MB of memory while there is new land, so there is at most one for every 512 MB that the server can use.
- While a tick takes more than 45 ms (`pause-above-mspt`), new land and pictures below links wait, and drawing uses at most 5 percent of a core (`core-percent-while-busy`).
- The main thread only looks up where players are, once a second, and only while somebody has the map open or a website asks. With very many players this is spread over several ticks. Right before player data leaves the server, the map checks again who can be shown, so players who have hidden in the meantime are left out, and so is what they ride.
- Data from other plugins, such as towns and claims, can mostly be read only on the main thread. All modules together use at most one millisecond of each tick for that, however much there is to read. Players go first. Nexo furniture has a millisecond of its own.
- After a change, modules read only what changed, if the other plugin says what that was. If a read took longer than half a second, they rest for as long as it took. If another plugin cannot be read, the map keeps what it has. It tries again after a second, then less and less often, but at least once a minute. Everything else happens on other threads.

## Web server

- [Jetty](https://jetty.org) runs inside the plugin and serves the page. Files are already compressed and browsers keep them forever, so a visit costs the server a few milliseconds.
- Pictures below links are drawn when a chat asks for them, one at a time on a low-priority thread. They stay in memory for a minute and are never saved.
