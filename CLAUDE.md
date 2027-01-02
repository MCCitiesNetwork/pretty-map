# PrettyMap

Paper plugin, Java 25, Minecraft 26.2 to 26.4.1, built against 26.3. Package `com.minecraftcitiesnetwork.prettymap`.

- `./gradlew build` builds, tests and checks the style. `./gradlew collectJars` puts the plugin and all modules into `build/jars`.
- Where things lie, for several platforms of which only Paper is there yet (Fabric is to be the next):
  - `api`: what plugins and mods of all platforms may use, such as `Marker`. `core`: the map itself with its page, settings files and nearly all tests. Neither has a platform's API on its
    classpath, so a class that needs Bukkit does not compile there. What the server brings along anyway, such as Adventure and Gson, is listed in `core/build.gradle.kts`.
  - `platforms/paper/plugin` (`:paper`): all that needs Paper. `platforms/paper/modules/<name>` (`:paper-<name>`): its modules, whose jars are still named `prettymap-<name>`.
  - Another platform goes beside it as `platforms/<platform>/plugin` and `modules`, in `settings.gradle.kts`, with a configuration `distribution` that the root project collects.
- Packages did not change with that: `memory`, `steps`, `command`, `marker` and `api` have classes in two projects, and the published `prettymap-api` has the classes of both. Plugins were built
  against those names, so never move a class of `api` to another package. `PrettyMapApi` is in `:paper`, as it takes a Bukkit `Plugin`.
- `core/src/test/page` tests scripts of the page in Node, without a browser: `./gradlew pageTest`, which is part of `build`. Write one there for whatever
  works things out. What draws needs a real browser.
- `core/src/test/browser` opens the page of a tiny made-up city (`SmallMap`) in Chrome, without a Minecraft server: `./gradlew browserTest`, on GitHub with
  every push. Its two files run at once, each with a Chrome and a city of its own. Keep it to about ten checks. It never waits for a fixed time and never compares with a stored picture, or it would fail at random.
- Tests run side by side in one JVM (`atOnce` in `core/build.gradle.kts`): classes at once, and the methods of those that say `@Execution(CONCURRENT)`. What works against the clock gets
  `@Tag("clock")`, as `MapWorkerTest` has: then it runs in `./gradlew clockTest`, part of `build`, after the others and all at once, as it mostly waits.
- `PluginStandIn` runs a module in tests without a server, and `StandIn` stands in for classes of other plugins as well. `tickUntil` passes millions of ticks in a second, so such a test needs
  `read-again-after: 100000000`, or the regular reading hides that an event did nothing. Do not go higher: times 20 it has to fit into an int.
- On GitHub five parts run on five computers (`.github/workflows/build.yml`), and the job `build` says whether all have passed. `-Pprettymap.part` picks one of the parts of `test`.
- `anvil` reads region files, `city` finds out what can be seen, `shape` reads models and textures, `store` writes the
  files, `build` is the thread that keeps them up to date, `web` serves it all. The
  page is in `core/src/main/resources/web`.
- `MapWorker` is the one thread that draws all worlds; `WorldDrawing` is the state of one of them.
- What only drawing needs is large, so `MapWorker` gives it back (`relax`) once nothing was drawn for a minute: the builders and models read from packs at once, and buffers for reading, packing and differences
  once nothing was packed for some seconds either. Whoever keeps more than some kB for that needs a `relax` that `WorldDrawing.relax` calls, and makes it anew when it is needed. `PackFiles` keeps the lists of the packs, which are small.
- Above 100 percent, `BuildThreads` builds several patches of new land at once. Only building happens there, and `EarlyPacker`
  packs those files that no other patch has a part in. `takeOff` gets the chunks, which `ReadThreads` have read and worked out the fingerprints of, and `land` writes the
  pieces, both on the thread of `MapWorker`, which alone may touch the ledger and the store. Every patch goes through that thread, so give it as little to do as possible.
  A patch in between is a `Flight`. It counts as shown, so what changes meanwhile is kept in `late` and drawn afterwards.
  Whatever makes a patch look different as a whole has to remove its flight.
- A `PatchBuilder` uses the memory of its pieces again, so it gets its next patch only after `land`.
- `api` is what other plugins use: change it only so that they keep working. `marker` keeps what they add and tells pages
  the difference. On the page `web/marker-book.js` follows that, and loads `web/markers.js` once there are markers.
- A layer that is hidden at first and has more than 100 markers comes without them (`MarkerNews.FEW`). `book.bring` sends for
  them once somebody switches it on or searches; until then `isHere` is false and `markers` is empty.
- `memory` finds out what is built. `ServerSections` and `ServerMaps` are the only classes that know the insides of the server; without the first
  `EventWatch` does the same with Bukkit alone. `-Dprettymap.api-only=true` forces that.
- `Unseen` lists what changes about blocks without being seen, such as the age of sugar cane. `ChunkSection` leaves it out, or
  the map draws all day while nobody builds. A pack that shows such a thing does not get it on the map.
- An update must give the same bytes as a full drawing: `PatchUpdateTest` and `MapUpdateTest` compare them after random
  changes. `-Dprettymap.changes`, `-Dprettymap.rounds` and `-Dprettymap.seed` make them longer or different. GitHub makes them longer, always with
  the same seed, so a failure comes from what was pushed. Try other seeds by hand after changes to drawing. Before cutting them shorter, plant a few faults and see whether they are still found.
- Browsers keep each version of a file for good, so a version must never be used for other content. That is why a new map does not
  begin at 1: somebody may have deleted the one before.
- Only what is in `platforms/paper` may use Bukkit. Everything else runs and
  tests without a server.
- `DrawingCostTest` fails when the map takes over 5 percent more space, or drawing over 10 percent more memory, than its numbers say, or as much less. When a change is
  worth it, put the new numbers there. It says nothing about time.
- `KnownCityTest` and `KnownShapesTest` compare with a map made by other means. They run only when `PRETTYMAP_KNOWN` and
  `PRETTYMAP_WORLD` name its folders.
- Kinds of block keep their numbers for good (`blocks.txt`): pieces on disk use them. `NameFile` reads that file and `props.txt`, and keeps the number of a name that was only half written. Raise `ChunkLedger.FORMAT` when
  the format of pieces changes, and `ShapeFiles.STYLE` when the same blocks are drawn in another way. Both draw every
  map anew, the second while the old one stays on show.
  Each world says itself how blocks looked when it was drawn (`DrawnLooks`), in the same file as what is drawn: a note for all worlds would be wrong after a kill.
  Which number a new kind gets is chance, as several threads meet kinds at once. So two maps of the same land may differ in the files of level 0, never in those from afar: compare level 0 by the names of its kinds, or
  write the same `blocks.txt` into both before, as `severalThreadsDrawTheSameMap` does.
- `WebServer` owns the connections (Jetty, https, HTTP/2, `moveTo` for another address while it runs), `MapServer` the answers.
  Make every part of Jetty inside `withOwnClasses`. Unit tests do not notice when that is missing: try HTTP/2 on a real
  Paper server after changes there or to the relocation.
- `preview` draws what chats show of a link, from the colours in the files of levels 1 and 8 to 11. It never saves a picture, never draws while the server is busy, and uses no
  Java2D, as small servers lack parts of the system for that. `LinkPreviews.find` and `readAddress` in `web/worlds.js` read the same addresses: change them together.
- All open pages of a world get the same packed news: `NewsPacker` packs a message once for all who have heard about as much before, and `NewsStream` puts the gzip stream of
  one page together from that. It works as packed bytes only point back at bytes that all of them have. So what one page hears alone goes through `News.own`, and
  every message to all has to reach every page, in order. `NewsStreamTest` unpacks what pages get that come and go.
- `OnTheWay` counts what visitors have not taken yet, or somebody who asks for thousands of files and reads none would fill the memory of the game. All
  together get at most a fifth of the heap, and whoever has some already only a small part of what is still free. Everything else waits for a turn (`goOn`) before its file is read, so it takes
  2 to 3 kB. Without room even for that, or after waiting for more than 25 seconds without taking anything, they hear 503: always without content, as refusals would wait as well. The files of the page itself have a
  part that is kept free of all else: browsers never ask again for a script or a picture that did not come. So whatever sends an answer goes through `MapServer.send`.
  It counts for each address, and within one for each connection, as a whole school may share an address: a connection that has some already gets only a third of what the others there left,
  and 503 for one that takes nothing reaches no other. Behind a web server in front that names nobody is a crowd (`OnTheWay.Who`): together it gets
  about half, or one program with many connections would hold up everybody, and each connection in it as much as an address.
  Whatever goes wrong while answering, also an `Error`, has to end the request (`MapServer.tryTo`), or its place is gone until the server restarts.
  Jetty does not tell when a connection ended just before `addFailureListener`, so `OnTheWay` itself has to end all waiting at some time.
- `Trouble` cuts off connections with HTTP/2 that ask and take back at once. Jetty counts two kinds of messages alike that browsers send for small files and that attackers send.
- `LightThreads` limits how many requests are answered at once, before anything can count them. Jetty begins each on a thread of its own, and with thousands of connections these alone fill the memory.
- `WebApi` answers other websites under `/api/v1/`, only while `web-api` is on. Its addresses and what they give are fixed: add to them, but
  change nothing (`docs/api.md`). It must not tell more than pages hear. A module answers there with `LiveFeed.answer`, which any thread may
  call, so it only promises the answer. `Proxies` says whose
  `X-Forwarded-For` to believe, for `VisitorLimit` and `Visits`. `api-hide` works on the first word of a path, so it also hides what modules answer.
- `GroundMap.heightsAt` is what plugins and websites hear of heights. Close to land that is not drawn it works out the ground itself, as
  the files in `tops/` have 0 there.
- Only the drawing thread needs the land from afar (levels 3 to 6), so `GroundLevel` has just the files in memory that are being drawn, as `GroundPiece`s, and none while there is nothing to do
  (`relax`). What was changed stays until its file is written. A drawing brings all that it needs before it changes anything, so one file that cannot be opened right now makes `put` and `draw` fail with nothing done.
  A file of level 3 that is broken is lost land (`hasLost`), never empty land: `GroundMap.draw` then ends before it writes anything, and goes on once the journal knows which patches are drawn again (`forgetLost`).
  One of level 4 to 6 is made again from the level before, with all that are broken beside it, one after the other from a list (`GroundLevel.mend`): calls within calls overflow the stack. So level 3 has to hold all there is, and is written before the others:
  after a kill `start` draws around the files that were written since the last save, and a patch that is drawn as a whole is `touch`ed, as files from afar may be behind it.
  What is only `touch`ed waits for the next save (`drawChanged` leaves it out), as each file is then read once for many patches. `save` has to draw it, or nobody would know of it after that.
- After a power cut a file may have its full length and end in zeros. Whatever reads files has to count that as broken, with an `IOException`: `Packer.unzip` looks whether the packed part ends where the file says, as
  zeros also say that there is nothing in it.
- Pieces hold a row of what lies beside them. `GroundLevel.set` leaves that row behind, and `spread` brings it up to date before anything is written. A piece that is new knows nothing of its neighbours yet (`fresh`).
  A large drawing goes in steps, and a file that a later step still changes waits for that one (`isLater`), or it would go out of memory and nobody would know any more which of its pieces are new.
- How high all is stays in memory for good, as `PrettyMapApi.heights` promises never to read or wait. `PackedTops` packs it to about 0.7 bytes for each 8 x 8 blocks, and finds each height within some nanoseconds. What is packed is never
  changed but replaced, so any thread may look. A start reads all of level 3 once for it, column by column.
- `HeightNews` collects changed heights for pages and forgets them once there are too many to tell: new land has thousands in each patch.
- `ChunkLedger` keeps only some of its chunks in memory as well, 2 x 2 region files at a time, which are one gzip part of `chunks.gz` (`PackedParts`). What was changed must reach the disk
  only with the list of drawn patches, in `save`: any sooner, and a kill leaves patches that count as drawn with old blocks. Go through chunks with neighbours together, or each part is read many times.
- No size that an owner sets is cut down. `Worlds.tooLarge` only refuses what the server has no memory for (then the map stays as it was drawn), and `FARTHEST_BORDER` only limits what a new map begins with. So think of a world of 196,608 x 98,304 blocks:
  it has 1.7 million files, 74,000 region files and heights whose number does not fit into 31 bits. Whatever goes through all files, patches or regions may do so once at the start, and otherwise only a part at a time, as
  `WorldDrawing.look` does. `FileBook` holds what is known of each file in about 10 bytes: never keep an object for each.
- `WorldDrawing.passEmpty` counts patches as drawn at once when neither the world nor the map has anything there, as most of an area is that reaches farther than anybody has been. What makes a patch look different has to
  stand in `isEmpty`: region files also around its edge, the memory of the server, props, and what the map had drawn there. The ledger must go on saying that there was no chunk, or nobody notices when one comes. `EmptyLandTest` has a place for each that looks empty and is not.
- Pages get all of `list.gz` only up to 100,000 files (`PieceStore.listForPages`). In larger worlds `City.knows` says whether the files of the finer levels are known at a place, and sends for that part of the list.
  Until it is here, `choose.js` keeps the rough city and `pieces.read` waits. A part that does not come, whatever the answer, is asked for again and never taken for empty, or the page shows open sea.
  `-Dprettymap.files-at-once=1` gives any map its list in parts: `picture.test.js` runs like that. A new address below `data/` has to stand in `MapServer.DATA` as well, so test it through the web server.
- Whoever takes a patch off `ledger.drawn()` also takes its view (`views.take`). Otherwise the next change there draws only itself, and the patch counts as drawn while the rest of it is lost.
- `WorldDrawing.open` is a sorted list of the patches that are still to be drawn, so that picking one does not go through all of a large world. `countOpen` says how many there have to be, and when the list
  has another length, it is made anew. Whoever changes what counts as drawn, broken or under way need not tell it, as long as that number changes.
- `WorldDrawing.trim` deletes what was drawn of land outside the map, once it is smaller or has another middle. The order matters for a kill: first
  the ledger forgets those patches, then they come off the land from afar, and only then their files go.
- `area.txt` in the folder of a world (`DrawnArea`) says which area it was drawn for, and with which `Sight`: kind, roof and depth of caves. Another sight draws that world anew.
  Land outside a new area goes only after a second `/prettymap reload`, and never because of a start: `PrettyMap.withoutLoss` keeps the area from before. The same goes for a map that older
  versions ended at 40,000 or 30,000 blocks and that the settings want larger (`DrawnArea.wasCut`): its owner has never seen that, and it can take a lot of the disk. Whoever gives `PrettyMap.add` another area asks `lostBy` first.
- `MapWorker.remove` and `add` are followed in their order, so both together exchange a world while the server runs. Pages get the files of the one before until the new one is open.
- `docs/map-format.md` describes every file of the map. Change it together with `PieceWriter`, `Dense`, `Guesser`, `web/piece.js` and
  `web/runs.js`.
- The page starts in `web/view.js`, which puts the parts together. List every new part in `index.html`, or it loads late.
  What imports `view.js` goes into the template `later` there, as do the scripts of modules: `start.js` starts them once `view` is set,
  because older versions of Safari let only the first script wait for it. Never import `view.js` anywhere else while the page opens.
- `choose.js` decides which pieces are drawn, `pieces.js` fetches only those and then what lies around the picture. Pieces
  of which only the underground is in the picture come last. `fade.js` lets fine pieces replace rough ones, and
  `sharpness.js` picks how much detail a computer gets. Screens with many pixels get more from above (`detailFrom`), but
  only after the first picture. What is painted over the city, such as the night, has its own step (`paintOver`), so it costs no detail without it.
  It begins anew with another graphics chip (`chipOf`), such as after somebody switched on graphics acceleration. Otherwise it climbs from what was enough the last time,
  but only one step in a visit where more was tried and was too much (`LIMIT`): without that, slow computers stutter after each easy place.
  Some seconds after the last slow look it goes back once to what was smooth before (`AGAIN`), as a game may have kept a quick chip busy for a moment. Where a limit was known before, it does not.
  Another chip counts only a few times (`MOST_ANEW`), as some browsers make up another name each time. The battery and the night must neither set nor hide a limit.
  `rest` counts how many frames the screen allows while nothing is drawn. The page also sleeps then, and that time must not count, or a slow computer passes for a smooth one.
  That number falls when a browser gives fewer frames for a while, such as on battery or on a screen with 30. The page then takes on detail until it draws just as few, and must notice when there are more again: pictures that
  come quicker, also those where only people move (`stir`), raise the number and take back what was tried since. Before that a page stayed at half of its frames until somebody opened it again.
  Uneven frames must not cost detail, so the mean of a look counts (`Pace`), never its quickest frames, and only a few looks in a row (`SURE`) that show many more say that more are possible. Few frames (`BUSY`) allow no more detail.
  Looks at pictures where only people move go on through whole pictures in between, as browsers mix both all the time. Try changes there on the frames of a real browser as well: one that is a little too slow shows some after one frame of the screen and some after two.
  Screens of 120 Hz count as 60 everywhere (`ENOUGH`).
- Height counts as distance in `choose.js` only above the roofs of the land that the camera looks at (`Camera.land`). Counted from the sea, a whole mountain lost its real
  blocks as soon as somebody leaned a little. `Camera.y` is no help there: it is up in the air while the camera follows somebody who flies.
- `PageFiles` names the scripts by a folder that changes with any of them, so browsers keep them for good. It finds them by
  their names in quotes. It also writes into `index.html` what the page would have to ask first (`known`). Without that,
  as when the page comes straight from the sources, the page asks.
- Files of the owner for the page lie in `settings/page` (`docs/own-page.md`). `OwnFiles` reads all of them at once, at the start and with a reload, and
  requests only look there, so no address leads to the disk. `PageChoice` says which can be used, and why not: a copy of a file that has changed since
  (`Origin`, the first line of each copy), an `index.html` without the places of the server, a script that loads what nobody has. Changed scripts and
  `index.html` are used together or not at all. `PageEdition` is one page as visitors get it: there are two while the owner has files, and
  `?page=built-in` opens the one without. The version of the other one is the sum of all their files.
- What only pages with files of the owner need stands in `index.html` between `// <own files>` and `// </own files>`, and nobody else gets it: without such
  files the page has to stay the same to the byte. `OwnPageTest` says so.
- `docs/own-page.md` promises owners what their scripts can count on: `travel.to`, `onClick`, `panel.add`, `listLayers` and a few more, also the colours
  of `map.css`. Keep those as they are. The browser test runs the examples there, by the names in their first lines. No part of ours and no module may be named `own`.
- `CoarseCells` makes what is seen from afar, and `Floating` keeps what has much air below it apart from the land: as part of it
  a plane would be a tower. What is thin or lies flat, such as snow and crops, only gives its colour (`Looks.cover`).
- `Skin` is one true colour for each block that is seen from above. Cells of 2 and 4 blocks wear it on their highest face
  (`WEARS_SKIN` in `web/mesh-cells.js`), so streets stay sharp from afar without more faces. The pictures of level 8 and up also have the shade in the
  corners of blocks (`Skin.light`, as `LIGHT` in `web/shaders.js`), so the page gives them none (`hasShade`). Those of level 1 have none, as it would cost 4.5 percent of the map.
- The colour of a cell is that of its walls: `CoarseCells.addUp` counts each side of a block by how open it is (`Looks.side`), so rooms and roofs do not change it. The highest
  cell of a column has none when only its top is open (`NO_COLOUR`). Glass has the colour of closed windows (`PANE` in `BlockShapes` and `web/shaders.js`): change both together.
- Before changing colours from afar, compare them with the same picture made of real blocks everywhere, and look at both: a smaller difference in numbers can look worse.
- `BiomeMap` has the colours of the biomes for each 4 x 4 blocks, taken where the highest ground is, for water at the highest water, and `BiomePaints` works them out as
  the game does. Pieces of level 0 carry them, and `CoarseCells` paints with them what is seen from afar. No face knows its
  biome: the shader looks the colour up by place, only for what is painted and only in pieces with more than one biome.
- Water has the same share of its biome's colour in `CoarseCells`, `web/shaders.js` and `web/waters.js`. Change them together. In `CoarseCells` the deep and the sky in it are
  divided by the light of the day, as the page does not light them from near by, but lights everything far away.
- The page behind the canvas shines through wherever the canvas is not opaque, so `painter.js` never writes alpha.
- What the first picture needs comes before all else on the line: `index.html` sends for the coarsest pieces and a few
  heights. Small files come at the end of `index.html` itself (`PrettyMap.brought`), so that nobody waits for a second answer.
  The shapes of blocks are sent for once real blocks are close to being drawn (`Chooser.isNearBlocks`).
- `AppManifest` tells browsers how to install the map as an app. Its icon is `web/app.png`, made from `docs/images/app-icon.svg` without its round corners, or
  the owner's `app-icon.png`, which `Icons` reads. Ours may be cut to a circle, so keep its edges empty.
- `heights.js` knows exact heights only of some places. `at` gives null and sends for them when they are not here, `atLeast`
  something lower, `rangeIn` the lowest and highest of a rectangle, roughly but always at once, and `when` waits for exact ones. Never ask for all heights: large worlds have hundreds of MB.
- The page never gives up: whatever does not come is asked for again. After an update of the plugin, open pages load anew
  (`openNewPage`), so the scripts only have to read what this version writes and what lies on disk from before.
- `PieceStore` packs quickly at first, and `tidy` makes files small while there is nothing to draw: `Dense` writes the pieces
  of level 0 to 2 in fewer bytes, and `Squeezer` finds the smallest gzip. What they show and the version stay.
  Files of level 7 are so small that all lie in one (`props.log`, a `NoteFile`). Nobody else may notice: ask `content`, `write` and `delete`, never for their path.
  A file takes it many short steps (`LooseFiles`), as a change must not wait: whoever writes or deletes a file has to tell `LooseFiles`, or what it made of the old one takes its place.
  Levels 9 to 11 keep the gzip of Java, with `Cuts` to say where it should use other codes, as browsers unpack that quicker.
  A file of level 0 becomes a guessed one instead (`Guesser`) when that saves a block of the disk (`PieceStore.better`), as gzip is quicker to read.
  Everything else, such as `Difference`, knows only plain pieces, and `Dense.widen` and `widen` in `web/runs.js` must give back
  the very same bytes. Raise the number in `PieceStore.PACKING` when files should be packed in another way.
- `Choices` keeps what the owner chose by command, as nobody but the owner writes to the files in `settings/`. `PrettyMapSettings.with` puts both together.
- What pages know of the settings is `PrettyMap.about()`. After a reload open pages get it as the part `:settings`, `City.follow` puts it into `view.about`, and
  `settings.onChange` tells whoever has to do something then. So read `view.about` each time instead of keeping a value. What only a new page can show stands in `FIXED` in `city.js`.
  Never put a setting into the version of the scripts, or everybody loads all of them again.
- `DrawingRules` and `WebRules` are what the drawing thread and the web server know of the settings. Both ask for them anew each time, so a reload needs nothing else.
  A setting that is only in `docs/settings.md` and not in the bundled file has to work when it is missing: `SettingsLoader` fills in only what is in the bundled file.
- `SettingsLoader.loadToFollow` is for a start or a reload, and remembers what stood in the files, so that `/prettymap` can tell admins which ones changed since
  (`changedFiles`). A choice by command while the map runs reads them with `load` alone, as nothing moves the web server or the worlds then.
- What visitors and players read goes through `messages.yml` (`Messages`): `say('name', 'English')` or `data-say` on the page, `GameTexts` in the game, `cards.` in modules. The English of the page stands
  in both places, and `MessagesTest` fails when they differ. Write such a text into the page as text, never as HTML. Answers that only admins get stay in the code.
- Every line in the console names the plugin. What goes through the logger of the plugin does by itself, and answers to commands do through `PrettyMapCommand.tell`, never through `sendMessage` alone.
- Worlds have their settings by id (`PrettyMap.Wish`), never by place: the list may be in another order after a reload.
- `PluginFolder` says what lies where: `settings/` is the owner's, `generated/` can be made again. Never write anything into `settings/` but a file that is missing, or
  put anything into `generated/` that an owner would miss. `OldFolder` moves what version 0.1.4 left; each step can be the last before a crash, and `OldFolderTest` tries that.
- The map starts with `PrettyMapPlugin.begin`, again after each failure. What may happen only once stands in `beginOnce`. Jars of modules are read
  before, or their commands would be missing.
- Paper keeps the object of every plugin it ever had, also after PlugManX has loaded a plugin anew, and other plugins may keep a `LiveFeed` or the `MarkerService`. So whatever ends lets go of all
  it had (`letGo`, `LiveFeed.closeAll`, `MarkerNews.close`), or each reload leaves a whole map in memory. New fields of `PrettyMapPlugin` that hold something large belong into `letGo`.
- A page asks only once which worlds there are. So `PrettyMap.expect` hears of all that are about to open, and until each is open or has failed, pages hear of none and wait.
- `Visits` knows only whether somebody from outside opened the page. Never keep addresses.
- `keep.js` is the only one that touches `localStorage` and `sessionStorage`: some browsers forbid both. When the page cannot start,
  `sorry` in `index.html` says why, with details to copy for whoever runs the server, so it never just stays empty. Errors count
  only when there is no map a few seconds later, and those of scripts from elsewhere ("Script error.") never do. Every script tag has
  `data-cfasync="false"`, or Cloudflare's Rocket Loader holds it back. The page also knows its own scripts by that, and opens again when one of them did not come. Never do
  that for others: web servers in front add some, and browsers block those.
- The page sleeps while nothing changes. Call `touch()` when the picture is another one, `wake()` when it may soon be.
- Some seconds after somebody goes to another page, only the pieces in the picture and the rough city on all sides stay on the graphics chip (`keepOnly`). The rest comes
  back out of the browser's store. Until then the rough city has to stand in: without it, whoever comes back and turns around at once sees sea.
- Memory: give large arrays back with `free()` when done. The page itself calls `giveBack()` of `aside.js`, which leaves that to a worker. Shaders hand as little as possible from corners to pixels,
  since the graphics chip keeps that for millions of corners. Upload a texture in one call.
- Everything is drawn on `film.js`, which smooths edges and is given back while the page sleeps. The canvas itself has no
  depth. Whoever binds another framebuffer binds the one from before again.
- Asking the graphics chip anything about a program makes the page wait until it is made. `makePrograms` asks after all are
  started, and what loads later, such as `props.js`, uses `makeProgramAside`, which does not hold up any picture.
- `file.js` fetches files, and only the differences when the browser has an older version. `PieceStore` works those out only from versions that somebody has asked for, or that were there at its start.
- `mesher.js` runs in workers and turns pieces into faces with `mesh-blocks.js`, `mesh-cells.js` and `mesh-ground.js`.
  The shapes of blocks are read by one more worker, which ends then (`showShapes` in `pieces.js`): what reading leaves behind would stay for a long time.
  It starts while the shapes are still on their way (`awaitShapes`), or they come 160 ms later.
  The workers also fetch and unpack what heads, banners, signs, maps, texts, lamps and props need: take `load` from `aside.js` for such files. Browsers do part of
  unpacking on the thread that asks, and on a phone that cost every fifth picture in flight.
- The faces of real blocks are found twice: by `core/src/main/faces/faces.ts`, a program for WebAssembly that `quick-faces.js` runs, and by `meshSlowly` in `mesh-blocks.js`,
  where a browser forbids that or a piece is very large. Both have to give the same bytes: change them together, then `npm ci` and `npm run make` in `core/src/main/faces`, which
  writes `quick-program.js`. `faces.test.js` compares them on made-up land. After larger changes compare all files of a real map, too.
  `./gradlew facesTest` says whether the program is the one its source makes; GitHub asks that with every push.
- Guessed files are read in three places that have to make the very same guesses: `Guesses.java`, which also writes them, `core/src/main/faces/guesses.ts` in the same program as the
  faces, and `web/guesses.js` where that cannot run. Change all three together, with whole numbers only, and raise the number in the letters `LMG1`, or files on disk come out wrong.
  `PageReadsTest` compares them on made-up land. The program finds faces straight from the runs it has read (`readQuickly`), so nothing is laid out twice.
- Never throw such a program away to save memory: browsers give it back only much later, and a page took 60 to 160 MB more. It has a limit for each piece instead (`LIMIT`).
- When measuring how soon the page is ready, take the last moment when `view.isComplete()` was false. `view.busy()` also counts what is loaded ahead, which begins sooner on a quicker page.
- `mesh-cells.js` makes one face of cells that look different, as long as that takes no more room than a face for each. The looks of
  such cells lie before the faces in the same texture, so `piece.first` says where the faces begin, and `CELLS` in `shaders.js` finds the looks for each
  pixel. How a look is written stands in both files: change them together. A pixel takes the average of four places, or it flickers when the camera
  moves. That part of the shader decides how long pictures with many pixels take: time them at 3200 pixels, also from straight above.
- PrettyMap itself knows nothing of players: all of that is in the module `players`, also its part of the page
  (`platforms/paper/modules/players/src/main/resources/page/players`). There `roster.js` holds who is on the map, `names.js` decides who is a little person and who a pin, and draws pins and names,
  `list.js` the faces that the panel starts with, `follow.js` moves the camera with a player, `following.js` says so at the top and ends it, and `player-card.js` shows who it is and where. Changes that need no new picture must not call `touch()`.
  Somebody whose way does not touch the picture (`isBeside` in `names.js`) keeps no page awake, so news of players must not call `wake()` of `redraw.js` for everybody.
- `Doing` is what the server tells of how a player gets about, as one number; `poses.js` has the same numbers and how each looks. Of whoever is only a pin pages get `UNTOLD`, no direction, and the height of the ground: what a page hears, anybody can read.
  New ones go to the end, as older pages know the numbers before. Websites were promised only the first four words, so they hear anything later as `pose` beside `on-foot`.
  `PlayerRules` says how much the map shows of a player right now (`Share`), from their own choice (`MapChoices`), the settings and what always hides them. Whatever is told of players asks it first.
  `PlayerWatch` reads each player in a step of its own, so a look can take some ticks, and somebody may hide meanwhile. So `Scene.askAgain` asks for all who were read in an earlier tick once more, in the same tick in
  which they are told. A look that does not end in the tick in which it begins asks at the end of it (`waitForNextTick`) for those whom pages know, and only takes over (`Scene.follow`) whom it has read in this very tick, as each question costs some microseconds. Never tell a `Scene` without that: `HidingTest` hides somebody at every tick of a second. `Rehearsal` loads what the first look needs.
  Showing less counts within a second, however seldom `every` tells places. The news carry `look` only when a setting of the page is not the usual one.
- `figures.js` is how each little person stands and walks, and `figure-painter.js`, which loads once somebody is near, draws them. It
  also asks the graphics chip who is hidden; the answer comes with a later picture. `Skin` turns every skin into one kind.
- What players ride is told only while all who sit on it, also on each other, show in full (`MountReader`): a mount that is there gives away whoever is in a seat,
  and one that turns alone, too. A new kind needs its look in `MountReader`, the names of its pictures in `MountPictures`, its boxes in `mount-models.js` and its seats and steps in
  `rides.js`. Those numbers are the game's own, so compare them on a server when the game changes. A page leaves out kinds and pictures it does not know, and riders then look as without a mount.
  Every message to pages without `all` has `movedBy`, or pages of older versions fail. `rides.js` places riders from the mount and draws both larger by the same amount, so nobody slides:
  never place a rider by their own coordinates while the mount is drawn. Legs move only while the mount does, or the page never sleeps.
  Boats and swimmers are drawn a little closer to the eye than they are, and as much smaller (`closerBy`): they look the same, but before the water that runs through them.
- What moves in front of the city goes into `view.moving` and calls `stir()`, not `touch()`: `film.js` then keeps the picture of the
  city and its depth, and only what moves is drawn again. The next `touch()` ends that.
- A module adds to the page with a `PagePart` (`PrettyMapPlugin.addPart`): scripts, styles, pictures, and news through
  `LiveFeed.send`. In the page `parts.js` is where they meet the rest, and `lead.js` lets one move the camera. Its files
  count for the version of the page, so open pages load anew when a module comes, goes or changes.
- `land.js` finds the land under a point of the window (`placeAt`): it follows the line of sight down to the hills, so ask it and
  never the flat ground of the camera. `onClick` there tells modules of clicks on the land. It listens to the
  document: markers and players listen to the canvas and come first, the panel listens to the window and comes last.
- `layers.js` is the list of what can be switched on and off. `markers.js` puts the layers of markers there, and modules theirs. They are in the panel, five at first and the rest behind "more"; those with `over`, which change how all of the map
  looks, are in the box that `look.js` opens from the buttons at the right.
- `layers` in `page.yml` is followed in two places: `MarkerNews` does it for layers of markers, so that hidden ones never leave the server, and `layers.js` for
  those that the page makes itself. `PageNews.OWN` has their ids: add new ones there.
- `relief.js` lists the layers of heights, contour lines, the sea level and the grid of maps, and `relief-painter.js`, which loads with the first one of these that
  is on, paints them over the finished city from the depth on `film.js`, before markers and players. A layer in the list can have an element `beside` it.
  A copy of the depth holds one point of each pixel, not its middle: `depth-spot.js` finds out which. Rough cells have the sea up to a block higher or lower.
  On the globe `city-depth.js` works out heights from the ball, as `BEND` in `shaders.js` does: change both together. It knows the open sea by its depth, which `BALL` and `SEA` there write.
- `grid.js` says where the lines of the grid lie: maps in the game begin at multiples of 128 less 64, not at multiples of 128 (`MapItemSavedData.createFresh`),
  and larger ones the same way, so every other line can fade from afar. Walls often stand right on a line, and must not become all line.
- `relief.js` also has the night. `time-of-day.js` says how dark it is, from what was chosen or from the clock of the world, which `WorldClock` tells pages
  only when their own would be wrong. `night-painter.js` darkens the finished city and leaves it lighter where lamps shine, `lamps.js` brings
  where that is, `rooms.js` the same under roofs and behind windows up close, and `city-depth.js` tells both painters which place of the world a pixel shows. The depth is copied once for both,
  and up close once more without glass: where the two differ there is a window.
- `LightDrawing` finds the lamps, in chunks as the server saved them. Those of new land come from whoever reads it to draw it (`Sought`), as unpacking a chunk takes most of the time, and are written once all of a region is drawn. All others
  it reads itself, only while there is nothing to draw, a few at a time. `LampLight` picks
  the light above the highest ground, and in boxes what lies under cover and can be seen from outside, and `LightFiles` writes both. It has nothing to do with pieces: light alone never draws the map anew.
  Its notes are in one file (`NoteFile`), which only grows until a third of it counts no more: as files of their own each would take a block of the disk.
  `LightFiles.put` writes the roughest level first, and notes of what was read follow only after `saveList`: so whatever fails or is damaged is found again. Raise `LightDrawing.STYLE`
  when the same chunks are lit in another way.
- `wishes.js` fetches the files of lamps and rooms: what is in the picture first, then what lies beside it, and several show in one picture.
- `card.js` is what the panel says about one thing: `markers.js`, `place-card.js` for bare ground, and modules show theirs with it. `coordinates.js` tells and copies coordinates, there and in `where.js`. `ring.js` marks the place on the map.
  "Copy link" adds `show=x,z` to the address: `view.toShow` has it at the start, whoever has something there opens its card, and the address loses it at once.
- `around.js` lists what is in the picture. Modules take part with their finder in `parts.finders`, which then needs `kinds`, the name of all, and gives a `place` for each.
- Small pictures in lists and on buttons come from `pictures-of.js`: an icon, a colour, or a sign of our own, which is a variable in `map.css`.
- `where.js` tells the coordinates under the mouse, or in the middle of the picture without one, and the height of the ground, which
  stays empty until it is known, and on the globe. Whoever types coordinates does so in the search. Heights for people and modules come from `steepLandOf` in `marker-ground.js`, as GROUND alone lies
  deep inside hills.
  A right-click opens its own small box. That and `look.js` are the only things besides the panel that open.
- `measure.js` measures lines and areas, and `where.js` loads it with the first click on the ruler. `measure-line.js` works out the numbers and
  `measure-picture.js` draws over the map. While it is open it hears of clicks before all others and calls `preventDefault()`, so
  whoever listens for clicks on the map has to look at `defaultPrevented` or `parts.claims`.
- `globe.js` curves the world into a ball, and `BEND` in `shaders.js` does the same for corners: change both together. The world stays
  flat for everything else. Whoever puts a place on the screen asks `camera.toScreen`, which also says whether the ball hides it,
  and never works with `matrix` alone. `UNBEND` goes back to the flat map, for biomes. Players are all pins while the world is curved.
- While all of the ball is in the window it only spins around its poles: `freedomAt` in `globe.js` says how far it may tip, lean and turn.
- `Camera.lift` keeps the middle of the ball in the middle of the window when the camera leans. It is in the matrix, so whoever turns a
  pixel into a direction without the matrix has to add it, as `groundAt` and `lookAt` do.
- `poles.js` finds the colours of the patches that cover the poles of a planet. The last pass of the ball in `shaders.js` paints them, together with its shade.
- `homeOf` in `index.html` says where a world opens, as the settings want it. `Camera.keepInside` keeps everybody over the world, and
  whoever moves the camera towards a place asks `camera.within` first, or it never gets there.
- `PageNews` writes down what pages know of `page.yml` and of the look of each world, but only what is not as usual. The page has it in `settings.about`.
  Whatever uses it has to follow `settings.onChange`. `docs/settings.md` lists all settings, and the file in the jar only the common ones.
- `wear` in `index.html` puts the theme, the accent colour and `hide` on `<html>` before the first picture, and `map.css` does the rest. So styles ask
  for `[data-theme=dark]`, never for `prefers-color-scheme`. `style.css` of the owner stands in `#own` and has to stay the last of all styles.
- How near, far and steep the camera may go depends on settings: ask `camera.reachable` and `camera.steepest`. A goal beyond them is never reached, and the page
  never sleeps. The colours of a world come from `lookOf` in `worlds.js`.
- `marker-sheet.js` paints names on a canvas that is no part of the page, as the first one takes a third of the time there. Safari 16 has such canvases, but its WebGL refuses them, and an error in the middle of a picture
  leaves it unfinished for good. So never conclude from a class that WebGL takes what it makes: try it, and have another way.
- `marker-signs.js` shows the names of icons under the mouse only, or always (`icon-names`). Names without an icon always show, as do
  those of a layer with `setNamesShown`.
  Icons without room are dots (`sign.dot`), and many with the same icon keep more room around them, so that the others can be seen. Whatever is under the mouse shows in full, over all others.
- `panel.js` is the one panel of the page: the search and the switch between worlds always, below them what it starts with (`#start`: players, layers, the list of what is in view), and in place of that whatever is open, such as a card.
  Each part that opens is a step in the history of the browser, so its way back closes it; the search is not. A new part is an element in `index.html`, or `panel.add` from a module, which gives it a button, or `panel.join` for a button
  elsewhere on the page, and `panel.putFirst` is for what a module shows above all else. Whoever takes a click on the map calls `preventDefault()` on its `pointerup`, or the panel closes.
- On a phone `sheet.js` makes the panel a sheet with three heights. It says how high it is in `--sheet`, and what lies at the bottom of the window counts with that.
- `platforms/paper/modules/*` are modules of plugin-infrastructure, loaded from `plugins/PrettyMap/modules/`. `Modules` owns their lifecycle:
  jars are read in `onEnable`, and start in the tick after the map begins. PrettyMap knows nothing of them.
  The entry class names no type of another plugin; a second class does. Their jars have to go through
  `prettymap-shared-relocation`, and the `-unshaded` jars are no use to anybody. Markers go through `api`.
- `Land` says which columns of a world are drawn; a module gives it to `PrettyMapPlugin.showLand`. `LandCut` turns it into a
  number for each patch, and the ledger keeps those, so only patches with another number are drawn again.
- `Props` is what stands in a world without being a block; the module `nexo` gives its furniture to `PrettyMapPlugin.showProps`.
  The files of level 7 say where they stand, `PropShapes` makes the models for `props.gz`, and `web/props.js`, which loads
  only once it is needed, draws all of one kind in one go. `ItemLook` is a line of `props.txt`, so its text must not change.
- Placed heads of players are props with the highest bit set in their number (`Prop.head`), which `web/heads.js` draws over the Steve that the block itself shows, a hair larger.
  So a skin that is missing only leaves Steve, and no skin ever draws blocks anew. `WorldDetails` knows which heads and banners stand where: from the region files while there is nothing to draw, and for chunks
  that change from `DetailReader`, on the main thread, a third of a millisecond in each tick. It only takes the lines of signs there, and they are read beside it. Where one stands and looks comes from its block alone (`Looks.stand`), so hidden blocks show none. In which chunk it stands says the region file, never the block: files that somebody has copied still name the old place, and the server does the same. `HeadSkins` gets each skin once, for all worlds.
  The number of a skin is made from its name (`HeadBook.numberOf`): never change how, as browsers keep these files for good. `SkinDownload` is also what the module `lands` uses. It and the module `players` ask only whom `SkinWebsites` names, and never Mojang unless the owner writes that there.
- New land is drawn with its heads, banners, signs and entities at once: whoever reads its chunks reads those as well (`WorldDetails.find`, `findIn`), or each patch would be drawn twice.
- A piece names each head at once, whether its skin is here or not, as its number comes from the name of the skin alone. So a skin that comes never draws anything again. The answer to a page leaves the place of a skin that is not here empty, and must not
  be kept. `:skins` in `LiveFeed` says which have come, and `web/slots.js` asks for those again. The page asks for pictures only when other pieces are in the picture, or while `Slots.isSettled` is false: whatever makes a name worth asking for again has to clear that, or the picture never comes. `HeadSkins` fetches first what pages have asked for.
- `WorldDetails` keeps the notes packed, and unpacks a region only when somebody asks (`detailsOf`): a city of 18 km has a million details. So go through them region by region, never ask for all of them often, and keep what is needed of all, such as which
  chunks have maps in frames, in a small list of its own. A region that is not noted yet stays unpacked.
- What the server told of a chunk may be lost when it is killed. The notes say which chunks have not been read since then from what it saved (`Note.ahead`), and the next start reads those again. Notes that cannot be written must never keep the ledger from being saved.
- Banners with patterns work the same way, with the second highest bit (`Prop.banner`) and `web/banners.js`. `BannerFiles` gives each design a number in the order they come, in `banners.log` (`BannerBook`),
  and paints a cloth (`BannerPictures`) only when a page asks. `web/own-looks.js` draws heads and banners, `web/slots.js` says where on the sheet each lies. A block with a look of its own is a `BlockDetail`:
  all kinds are read in one go for each chunk. `WorldDetails.seek` says which kinds the owner wants: others are not even read, and leave the disk once they are switched off. With a new kind every world is
  searched again; nothing is drawn anew for that.
- When the owner switches off the text on signs (`sign-text`), signs are not even read. Players write it, so it never reaches a page as text: `SignText` keeps only letters and styles, `Letters`
  reads the fonts of the packs, and `SignPictures` paints both sides when a page asks (`SignFiles`). A piece of level 7 says behind its props where signs are (`SeenSigns`, `readSigns` in `web/signs.js`), and in one number whether any
  says something else. The text is nowhere in the files of the map: `SignTexts` notes one number for all signs of a chunk, made with a secret, and reads the region file again when a page asks. What it reads has to
  add up to the number in the piece, or the answer is 404 and the chunk is looked at once more: browsers keep each answer for good. `web/signs.js` shows those close to the eye.
- What hangs or stands in a world without being a block goes the same way as details of blocks, through a second `WorldDetails` with files of its own: `EntityDetails` reads `entities/` of the world while there is nothing to
  draw, and `EntityReader` asks the main thread where an event says that something came, went or changed. It is no `Props`, so what plugins show with `showProps` stays apart. Each is a `Standing`: a model and how it stands. A new
  kind needs a `BlockDetail.Kind` (at the end, as notes go by their order), a line in `EntityLooks.of` for files and one in `EntityReader.looks` for memory. Both must end in the same method and give the same text to the
  letter, or a place is drawn twice. `EntityDetails.calm` leaves out what moves each time somebody looks (`Kind.mayMove`), or the map would draw all day.
- What maps in frames show (`maps-in-frames`) belongs to no world: `MapPictures` knows it for all, on the thread of `MapWorker`, and `MapBook` keeps each different picture once. The notes of a frame only
  name the map (`Kind.MAP`), so a repaint reads no chunk again. The server's files of maps are looked at every minute; `ServerMaps` tells sooner what one shows that was just hung up, but only of maps in memory: for any other the server reads a file in the middle of a tick. It reaches into the
  server, and without it (`-Dprettymap.api-only=true`) all comes from the files. The name of a picture is made from its colours and a number by chance. Browsers keep pictures by that name for good, so change
  neither how it is made nor what a file of `/data/maps/` holds. A prop has no room for so long a name: `Prop.map` spreads it over the turn, and `web/map-names.js` puts it together. Change both together.
- `web/maps.js` draws them with `own-looks.js`, in a sheet that grows with what is in the picture. Whoever renders for one player only is not known to the server, so such maps stay blank.
- `ItemLook.block` and `ItemLook.painting` are models that are no items: their names in `props.txt` begin with `#`, which older versions take for items that nobody knows. `ItemFaces` makes the faces of all three.
- Displays are such things, too: `DisplayLooks` works out how they stand, from files and for `DisplayReader`, which asks the main thread. A display counts once it is `YOUNG` ticks old, so numbers of hits never get onto the map. Files leave out what is
  usual, such as the background of a text or the properties of a block in its default state, so both ways have to fill that in alike.
- What displays of text say shows once a visitor switches on the layer `:texts` (`web/text-layer.js`): until then the page asks for none and does not even load `web/display-text.js`. When the owner switches off `display-text` it is as secret as what signs say. The files of the map know each text as a number made with the secret of that world (`DisplayTexts`), which is also its number in level 7 (`Prop.text`).
  `DisplayFiles` reads the world again when a page asks for those numbers, and `DisplayPictures` paints them. `web/display-text.js` turns them to the camera. From above the camera stands far away and zooms in,
  so what depends on how far something is has to count `camera.reach / camera.d`.
- A task that a running task gives to Bukkit's scheduler without a delay runs in the same tick. Whoever spreads work over ticks has to ask for a delay of 1.
- `ItemPictures` draws items as an inventory shows them, and `ItemIcons` makes icons of them for modules, on a pin (`ItemPin`). `marker.bukkit.ItemReader` says how an item looks. `ItemFaces` finds the faces of an item, for both that and `PropShapes`.
  Neither uses Java2D.
- The game draws chests, heads, banners and the like by code, so no file says how they look. `DrawnModels` holds their boxes,
  and `DrawnBlocks` says which block gets which. `Pictures` packs small parts of large pictures into shared layers.
- `PackCopies` gives the owner's packs: zips as copies in `generated/packs/`, so that somebody can replace one while it is read. `hide-blocks` is part of the looks like a pack:
  a hidden block keeps its number and has no faces, and water around it stays.
- `Packs` can change while the map runs (`PrettyMapPlugin.usePack`, or a reload). `MapWorker` then reads all shapes again, and draws anew
  only when blocks look different. `PackLayers` picks the files for this version of the game, `Sprites` makes the pictures
  that have no file of their own.
- `CardText` and `SettingReader` are for modules whose texts, lists and colours the owner of the server can choose. A line of a
  card is left out when something in it is missing, so what must not be shown is simply not given to it. `ShownFilter` is `only` and `hide` of every module: ask `mayShow`
  before reading a world from another plugin. `Currency` writes prices. The names of settings and their order are the same in all modules (`docs/settings.md`).
- `ModuleSettings` holds the settings of a module and reads them again. A reload hands them to `use` of the class that owns the markers, which changes what differs
  and never closes a layer, so the map is never empty and layers keep their ids. The files that modules had in 0.1.4 are in their tests (`config-0.1.4.yml`), as old ones have to go on working.
- `steps` is how modules read other plugins on the main thread: in steps of a few microseconds (`SmallSteps.Work`), and all of them together take a millisecond of each tick. Never give a
  module a time of its own, and never make one step of a list that grows with the server: copying, sorting or comparing it counts, too. `beginFirst` is only for what must not wait, as players:
  it goes before the others and leaves them half of the time. `PrettyMapPlugin.letGo` stops it, as each work holds on to its module.
  `EachOnce` goes through a list of another plugin while it changes, `Sought` past those that nobody asked for, `MarkerGroups` and `KeptMarkers` change only markers that differ, and `Roofs` knows heights
  without asking the server for a world, which only the main thread may. `ClassesAhead` loads what is needed later: a class takes up to a millisecond out of a jar.
- `ToRead` says what to read next: what an event named, or all of it, and when: after a long look it rests for as long as that took, so milliseconds in a second say nothing without the number of looks. Whoever reads says `failed` or `succeeded` in the end, also on the thread that shows it. Without that, what
  was asked for is lost until `read-again-after`, and nobody notices. When an event comes before the change, it has to be looked at twice, and a thing that is new may have no number yet: read all then.
- The module `nexo` has a millisecond of its own (`FurnitureMap`), as it works in most ticks. A chunk can take several (`Looking`, `Placing`), and when one fails the map keeps what it has of it. Nexo answers only questions about
  entities in a world, so `FurnitureLooks` asks with a stand-in, and `Notes` leaves out what changes without being seen.
- Ask other plugins only for what is shown: Realty's lists look up the names of all owners.
- The module `towny` copies what it needs of towns on the main thread (`TownReader.town`, and people of large towns some at a time), and its land on a thread of its own
  (`TownReader.land`), where `TownMarkers` also makes the markers. Towny's events only say that something changed. Whatever hides something belongs into `Realm`: names, sums
  and allies come from there. Both layers of land hold all icons, so either can be looked at alone. 2,000 towns with 98,000 blocks took 4 to 17 ms in all on the main thread and about 0.4 s beside it.
- The module `lands` works like `towny`, but copies the land on the main thread as well, as Lands promises other threads only to look up single places. 2,000 made-up lands with
  133,000 chunks took 2 to 12 ms in all there and 0.1 to 0.3 s beside it. It is built against the API of Lands 9.8 and should run from 7.25 on: name no class of the frameworks inside
  that API, as they moved (`ApiTest`), and look up by name what only newer versions have (`NewerLands`). What nobody can tell counts as hidden.
  `ItemIcons` draws the items that lands have as icons (`PrettyMapPlugin.drawItems`), on the thread that makes the markers, and only new ones: those asked for in vain
  while the markers are made are drawn afterwards, and the markers made again. `ItemHeads` gets skins, and never asks any address that an item names, only the id of the skin in it.
  With `show-changes-every` markers may only come from what `Held` gives, or something shows too early. `Looks` says which look may show all, always at a multiple of that time on the clock.
- The module `plotsquared` copies the fields of plots on the main thread (`PlotReader`), and works out outlines and markers beside it. Never ask PlotSquared for connected
  plots, the base plot or names: that may wait, or even write into its database. `ApiTest` fails when the module names one of those. It is built against 7.7, and also compiles against 7.3. Its events come before the change, and there are none for aliases and some
  commands, so `PlotNews` listens to both and `PlotMap` looks twice, and five times after a command. A mistake there hides behind `read-again-after`: test with `3600`.
  Two plots are merged only when both say so. `PlotGroup` lays plots, roads and crossings on a finer grid, so `Piece` finds outlines with holes. What `hide-info` hides goes no further than `PlotCards` and `PlotColours`.
  `PlotMarkers` keeps the markers of plots that did not change: whatever a card or colour depends on has to be compared there. 50,000 plots took 8 to 47 ms in all on the main thread and 0.05 to 0.1 s beside it.
- The module `quickshop` reads all shops of QuickShop-Hikari once and then only those of which an event tells. No timer looks for what was missed, so a new kind of change needs its event in `ShopNews`.
  All events of QuickShop share one list of listeners: one method takes them all, or each would hear every event. Only the phase `POST` counts. `RETRIEVE` comes whenever somebody asks a shop, so also
  while the module reads. `ShopUnloadEvent` only says that a chunk went. Some events come from other threads, and the id of a new shop is there only at the end, so `Place` names a shop.
  Whatever looks into the chest loads its chunk, and `ApiTest` fails when the module names it. What is in the chests comes from the event that QuickShop calls when it has counted, and at first from its
  database (`SavedCounts`). It counts deals, and only what the shop needs: -1 is unknown. A shop shows only while a stranger may find it with `/qs find` and look at it (`ShopReader`).
  `ShopManager.getShops()` hands out QuickShop's own maps, which change from other threads, too: `ShopReading` copies the shops of one chunk in one step, and never goes through such a map across ticks.
  `ShopWork` does all but what needs a server, so `ShopWorkTest` can let shops come, go and fail while it reads. What was taken from the news and then failed is lost, so all shops are read again, but only
  a minute later, as a failure may last. 10,000 shops took 31 to 41 ms in all on the main thread, 1 to 2 ms at most in a tick, and 0.1 s beside it.
  The first reading after a start took 62 to 107 ms there and up to 13 ms in one tick, as the first shops load classes, and 3 s beside it for all icons. One change took less than a millisecond on the main thread.
- `shops` is for modules of shops: `Offer` says what a card tells of prices, stock and room.
- `claims` is for modules that show land claimed in squares, such as `towny`, `lands` and `plotsquared`. `Piece` walks around joined squares: those that touch only in a corner are two pieces, and gaps are holes of `Shape.Ground`.
- `search.js` finds things. `found.js` works out what matches: names, for points also the lines of their card, and ids such as `3;4`. `markers.js` shows what was found, also when its layer is off. `travel.js` glides the camera
  to a place; whatever moves the camera otherwise has to stop it.
- `spring.js` moves whatever goes to a goal on its own: the zoom of the wheel, buttons and keys, 2D and 3D, `travel.js` and following. It
  keeps its speed when the goal changes, so never start it anew for each notch of the wheel. Fingers move the map at once, without it.
- `marker-shapes.js` makes areas only once their layer is shown, as a layer can hold thousands. `markers.js` makes only those that are new, in short
  steps with `turns.js`, so that the page never stands still. Measure such things with thousands of markers: a real city has too few to show what is slow.
- Areas on the ground (`Marker.ground`) are painted onto the finished picture by `marker-paint.js`, as the page knows heights too roughly to lay anything on a cliff.
  Each part is an upright box (`AREAS` and `EDGES` in `marker-shaders.js`), and each pixel looks up the depth of the city to see whether its place lies inside. So `convex.js` only
  has to make few parts without bays, and nobody waits for heights. A box must hold all that stands there: `standOn` in `marker-shapes.js` asks the rough heights, again after each change
  (`measureAgain`). Two parts have to work out the side between them in the same way, or a seam shows. `pick` asks for the land under the mouse, so a click on a leaning roof can find the claim behind it.
  Lines, circles and areas with heights of their own are drawn as before, by `marker-painter.js`.
- `relief.js` hands on its copy of the depth, so that the night, heights and areas need only one. `copyDepth` leaves blending off.
- `ReadAhead` reads the chunks of the next patches on `ReadThreads`, only for land that is new and only above 100 percent.
  Never read through the server's own region file objects: when a thread that does so is interrupted, Java shuts the file,
  and the server loses what it still had to save there.
- `WholeRegions` has each region file of new land read once from its start to its end before its chunks are, as a disk takes many times as long for a thousand small pieces. Time drawing from a disk that
  Linux has nothing of in memory as well, or such things do not show: most first maps are drawn like that.
- `RegionFolder` and `ChunkNbt` use their buffers again for the next chunk, so nothing may keep a part of them.
- `SharedChunks` keeps the chunks at the edge of a patch for its neighbours while new land is drawn without `ReadAhead`. A
  `RegionFolder` leaves its last file open, so whoever reads calls `close()` when done; it can be used again afterwards.
- `PatchBuilder.placeWhatLightReaches` never unpacks what lies too deep for daylight. Whoever changes how far light goes has to
  keep `REACH` right, or blocks are missing. `CoarseCells` works out colours only for the tiles that are written.
- `OpenAir` finds the air below whatever floats, however wide that is, by whole sections, and keeps it apart from closed halls and caves. Daylight begins there too,
  in real blocks (`leaveOutTheUnseen`) and in rough cells (`leaveOutRooms`). One wall can open or close all of a hall, so `PatchBuilder.update` also draws chunks far away
  from what was built, and their rough cells even when their real blocks look the same.
- `DrawingSpeed` times each step of drawing. It runs only when `PRETTYMAP_SPEED` is set as well.
  Its last line stands for all that was drawn: it only changes when something looks different.
- `docs/tried-and-left-out.md` says what was measured and did not go in, and why. Look there before trying it again. `docs/building.md` describes the folders for people: keep it in step with this file.
- Release: set the version in `gradle.properties` without `-SNAPSHOT`, commit, push, and wait for `Build` on GitHub. Then publish a
  GitHub release with the bare version as its tag, and the plugin and all modules attached. `Deploy Maven` publishes the API.
  Afterwards open the next `-SNAPSHOT`. A new library in the jar needs its licence in `META-INF/licenses`.
- `README.md` is for somebody who has never seen the map: pictures, install, comparison. Details go into `docs/`.
- Never commit textures, models or worlds.
