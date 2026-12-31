# How it works

- One thread for all worlds looks at the loaded chunks in the server's memory, five times a second. So it finds every change, whoever made it: players, commands, water, fire or other plugins. It draws only what the change can be seen in, and open pages get only the difference. A new block shows up in less than a second.
- While nobody has the map open there is no hurry: it looks every 5 seconds, and a change waits half a minute (`wait-while-nobody-looks`) for others in the same place. Whoever opens the map gets the changes that still wait within moments. Heights for plugins and websites, and pictures below links, can be that old then.
- The same thread looks every 5 seconds which chunks the server has saved again. That finds what was built while the map was off.
- While drawing rests to keep to `core-percent`, all of that goes on. A change does not wait because of new land: new land waits longer instead.
- On a server that keeps its chunks in another way than Paper 26.2 to 26.4.1, the map uses Bukkit's events and copies of chunks instead. Changes by commands and by some plugins then take longer to show up.
- With `core-percent` above 100, other threads read the saved chunks of new land, and two or more build it at once: two with 200, three with 400, seven with 1000, but always fewer than the computer has cores. Their work counts towards the limit too. Each needs about 100 MB of memory while there is new land, so there is one for every 512 MB that the server may use. With 100 or less there are none.
- The main thread only looks up where players are, once a second and only while somebody has the map open or a website asks for them.
- What other plugins have, such as towns and claims, may mostly be read only on the main thread. The modules read it bit by bit and share one millisecond of each tick for that, however much there is. Furniture from Nexo has one of its own. After a change they read only what changed where the other plugin says what that was. Everything else happens on other threads.
- While a tick takes more than 45 ms (`pause-above-mspt`), new land waits, and drawing uses at most 5 percent of a core (`core-percent-while-busy`).
- [Jetty](https://jetty.org) serves the page, inside the plugin. Files are packed already and browsers keep them for good, so a visit costs the server a few milliseconds.
