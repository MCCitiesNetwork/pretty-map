# Tried and left out

Ideas that were built or measured and did not go in, so that nobody has to find out again. Times are from one Mac with an
M4 and simulated lines.

## Brotli for the map files over https (December 2026)

Browsers take brotli over https, and it packs tighter than gzip. It was built in full with brotli4j 1.24.0 at quality 10:
files were packed while there was nothing to draw and kept beside the gzip ones, and gzip stayed for everybody else. The code
is on the branch `brotli`.

Opening the city on a line of 5 Mbit with a round trip of 150 ms, in Chrome, median of 7:

| | gzip | brotli |
| --- | --- | --- |
| First picture | 683 ms | 668 ms |
| Half of all faces | 5.96 s | 4.25 s |
| Complete picture | 8.37 s | 7.30 s |
| Sent | 4.99 MB | 4.32 MB |
| Files of the levels on disk | 59.2 MB | 109.7 MB |
| Plugin | 4.26 MB | 5.57 MB |

Why it was left out:

- It nearly doubles the space the map takes, and the first picture comes no sooner.
- It needs a native library for each kind of computer. It was never run on Linux or Windows, nor behind Cloudflare, nginx or
  Caddy.
- Packing this city takes about two more minutes of one core.

Other ways: no maintained encoder in pure Java was found. zstd saves less on most files (48.7 MB for the whole map, brotli
47.7 MB), only the newest Safari takes it, and Cloudflare does not ask the server behind it for zstd.

What would change this: many visitors on slow lines, or a way to keep only one of the two copies on disk.

## Other ways to make the map smaller (December 2026)

Measured for the dense way of writing pieces (`docs/map-format.md`), which went in. It takes the levels of one city from 64.1
to 45.4 MB. Percentages are of the size before, on a sample of the files of level 0 unless it says otherwise. These did not go in:

| Idea | Outcome |
| --- | --- |
| Guess each run from the columns around it and write only what is different | 94 to 109 %, as gzip then finds fewer repeats |
| Order the runs by layer instead of by column | 112 to 127 % |
| Lengths and kinds in lists of their own | 76 %, against 69 % for one list of both |
| Also compare with the north-western and north-eastern column | 0.4 points less, for more code |
| Columns that differ from their neighbour only in the last run | 0.8 points more |
| Gzip set to look for few repeats (`FILTERED`) | 9 points more |
| The picture on top (level 1 and 2) in the order of a Hilbert curve or in blocks of 8 x 8 | 5 to 7 % more than row by row |
| The same with marks for "as to the west" or "to the north" | 13 % more at level 1 |
| Dense pieces also while drawing | no gain on disk in the end, and changes take more bytes on the line: the list of runs is sorted by how often they come, so one block can renumber it. In 188 of 666 tries with one block more or less, the difference took more than a quarter of the piece |

Still open:

- The picture on top of level 2 packs 11 % smaller with its colours sorted, those that come most often in one byte, and at
  level 1 hardly at all. That is 0.4 % of the map.

### Small files together in bundles

Each file wastes part of a block of 4 kB on disk, half of one on average. Bundles hold the files of a piece of land one after the other, while pages
still get each file by itself. A file that changes becomes a file of its own again, and what the bundle has of it is lost space until the
bundle is written anew. Here that happens at once when a bundle takes more blocks than its files would by themselves. This was worked out
with the real sizes of all files of two maps, and counted after each single write. It was not built in this form. Land of 1024 blocks for each bundle:

| | A city | A planet |
| --- | --- | --- |
| Files of their own | 47.5 MB | 79.0 MB |
| Files up to 8 kB in bundles | 44.2 MB | 78.2 MB |
| All files in bundles | 41.4 MB | 72.4 MB |
| Bytes written more than by the version before, 1,000 changes, up to 8 kB | 0.6 % | 0.0 % |
| The same, all files | 465 % | 378 % |
| 1,000 changes with quiet time after every 20, up to 8 kB | 41 % | 2 % less |
| The same, all files | 2,108 % | 2,389 % |

All files in bundles write far too much. With only the small ones the map never took more blocks than before, neither after any of 8,000
changes nor while all was drawn anew, and with bundles that wait until writing them is at most 4 % of all writing, a city that changes all day still
takes 3.9 to 6.5 % less than with files of their own.

Why it was left out all the same: it saves 7 % of a city and 1 % of a planet, for about 470 lines that every reader and writer of a file has to go through.
It also breaks what `docs/map-format.md` promises, that the files of the levels lie on disk and are up to date: a web server in front that gives them out by itself
would miss 1,007 of the 2,279 in that city, so there would have to be a setting to do without bundles. Not tried: how long writing a
bundle holds up a change on a slow disk, and kills in the middle of it. What would change this: maps of mostly small files, or a promise that nobody uses.

### A packer of our own that guesses each block

This went in after all, for level 0: see "The packer that guesses, in the plugin" below. What follows is from before.

Like the strongest packers, it guesses each block from those below and beside it, learns while it goes, and writes only how wrong it
was. Stretches where nothing around changes take one guess, and a column like the one beside it takes one as well. A version
in JavaScript packed and unpacked 110 files of level 0, chosen at random, and gave back the same blocks:

| Files of level 0 | Size |
| --- | --- |
| Now | 100 % |
| zstd, level 22 | 97 % |
| Zopfli, 15 rounds | 94 % |
| LZMA | 92 % |
| Brotli, level 11 | 91 % |
| Our own | 63 % |
| Our own, one guess for every single block (worked out, not built) | 53 % |

For levels 1 and 2 only the size was worked out: 64 and 72 %. The whole map would take about 29 MB instead of 43.

| Time to read one file of level 0 on an M4 | Now | Our own |
| --- | --- | --- |
| Chrome | 0.5 ms | 9 ms, at worst 43 |
| Chrome, slowed down four times | 2 ms | 35 ms, at worst 164 |
| Safari's engine | 0.4 ms | 7 ms, at worst 33 |

A lighter version keeps most of that. It remembers in three small tables what came last in the same surroundings, and each guess
takes the average of two chances instead of weighing seven. It also gave back the same blocks:

| Files of level 0 | Size | Time to read one, in Node on an M4 |
| --- | --- | --- |
| Now | 100 % | 0.4 ms |
| The light one | 68 % | 2.8 ms |
| The heavy one | 63 % | about 9 ms |

With the same guesses, but gzip to write them down, files took 91 to 101 %.

In WebAssembly the light one takes 1.6 ms, and the program for it is 2 kB. With that it was tried on the page itself, on an M4, with
files of level 0 only. "All levels" stands for the most that could be won: levels 1 and 2 also came with 69 % of their bytes, but
cost no time to read. Each number is the middle one of three, first Chrome, then Safari's engine:

| Until the picture is complete | Now | The light one | All levels |
| --- | --- | --- | --- |
| Opening the map, 10 Mbit/s | 1990, 1972 ms | 1862, 1900 ms | 1750, 1781 ms |
| Moving on three times, 10 Mbit/s | 2430, 2412 ms | 2084, 1876 ms | 1648, 1899 ms |
| Opening the map, 100 Mbit/s | 507, 542 ms | 511, 607 ms | 531, 569 ms |
| Moving on three times, 100 Mbit/s | 621, 585 ms | 614, 570 ms | 623, 574 ms |

Why it was left out: only slow lines gain, and mostly while moving about. Slower computers gain less. That is too little for a second
packer in Java and a program in WebAssembly that has to be kept in step with it. What would change this: a much larger map, or many
visitors with slow lines.

### Both packers of our own again, and what a file costs until it is drawn

A second packer writes the runs in tables of its own (rANS) and is read by 7 kB of WebAssembly. It was limited by a rule that reading may take at most 5 % longer. That
rule guards little: in Node on an M4 reading a file of level 0 takes 0.5 ms, and making faces of it 15. So both packers were compared on files of 0.1.5, with that in mind.
Sizes are of the files of level 0:

| | A city | A planet |
| --- | --- | --- |
| The quick one | 84 % | 77 % |
| The light one above, that guesses each block | 68 % | 57 % |

On levels 1 to 10 the light one was worked out only for cells. There it is hardly better than the quick one, as most of level 1 is the picture on top.
Whole maps in blocks of 4 kB, worked out from about 40 files of each level and the real sizes of the maps with the tighter gzip:

| | A city | A planet |
| --- | --- | --- |
| 0.1.5 | 52.4 MB | 84.1 MB |
| Tighter gzip | 48.3 MB | 78.7 MB |
| The quick one everywhere | 45.4 MB | 68.2 MB |
| The light one for level 0, the quick one for the others | 41.1 MB | 58.3 MB |

From the packed file to the faces, in a worker, mean of 41 files of level 0. The light one is counted a little too high, as the runs were read a second time:

| | gzip | The light one | Reading the light one alone |
| --- | --- | --- | --- |
| Chrome, a city | 17.5 ms | 20.6 ms | 3.5 ms |
| Chrome, a planet | 13.5 ms | 16.7 ms | 3.4 ms |
| Safari's engine, a city | 15.2 ms | 18.3 ms | 3.5 ms |
| Safari's engine, a planet | 11.0 ms | 14.0 ms | 3.5 ms |

So by itself it is 18 to 27 % more work for each file up close. The next part takes that back.

A list of common columns for the whole map, so that files need not repeat them, saves at most 1.1 % of the quick one in the city and 0.7 % on the planet. It was made of every
third file and tried on others. Only 7 to 11 % of the new columns of a file are in such a list, even with all that occur twice.

### Faces made in WebAssembly, straight from the columns

The light packer knows which columns are equal. Copying the faces of columns whose surroundings came up before does not help: on the planet that is 3 % of them, and finding
faces takes 8.7 ms instead of 8.9 even if copying were free. In the city it is 49 %, and there it would save 6 of 11.5 ms at best. The first two things below save 4.9 ms there without it.

Most of the time went into asking about each face on its own. A block has about nine, and fewer than one of them shows. Three things help, and all give the same faces:

- Ask once for each side of a block which of its faces are hidden, as bits of one number, and remember the answer for each pair of blocks.
- Skip water as far as it goes on alike on all sides.
- Do it in WebAssembly, on the columns as the packer left them. Then nobody has to fill a box with all blocks. Reader and face maker together are 11 kB.

From the packed file to the faces, in a worker, mean of 41 files and what the slowest twentieth takes at least. Level 0, on an M4:

| | Chrome, a city | Chrome, a planet | Safari's engine, a city | Safari's engine, a planet |
| --- | --- | --- | --- | --- |
| gzip, faces as today | 17.7 / 31.8 ms | 14.3 / 19.6 ms | 15.5 / 25 ms | 11.0 / 15 ms |
| gzip, the first two in JavaScript | 12.8 / 29.3 ms | 13.1 / 17.5 ms | 10.8 / 26 ms | 10.3 / 14 ms |
| The light packer, the first two in JavaScript | 15.7 / 33.3 ms | 16.0 / 21.9 ms | 13.7 / 28 ms | 13.4 / 19 ms |
| The light packer, faces in WebAssembly | 7.5 / 17.7 ms | 7.2 / 10.4 ms | 7.5 / 18 ms | 7.2 / 10 ms |
| gzip, faces in WebAssembly | 5.7 / 12.5 ms | 5.8 / 7.7 ms | 5.5 / 12 ms | 5.5 / 7 ms |

So the light packer takes 35 to 58 % less time than the page does today. With the same way to make faces, gzip stays 1.4 to 1.9 ms quicker. The faces in WebAssembly are worth
having without a packer of our own, too.

All four new ways but one were compared with today's faces in all 3616 files of level 0 of both maps, and gave the same to the byte. The light packer with faces in JavaScript was compared
in a few dozen files only.

The faces in WebAssembly went into the page, for gzip as it is (`core/src/main/faces`). There it does one piece at a time, which takes 1.0 to 1.2 ms instead of 3.6 in Node, and a quarter of
the memory. All 14,464 pieces of both maps still get the same faces to the byte; 15 of them are too large for its memory and are made as before.

Until nothing in the picture is missing any more, in the page itself, on an M4 with files that come at once. Six steps of a visit together, the middle one of five visits:

| | Before | Now |
| --- | --- | --- |
| Chrome, a city | 1159 ms | 1089 ms |
| Chrome, a planet | 994 ms | 937 ms |
| Safari's engine, a city | 1131 ms | 1016 ms |
| Safari's engine, a planet | 981 ms | 833 ms |

That is less than the workers save, as the page then hands the faces to the graphics chip in small portions. A single step varies by 20 ms from visit to visit.

What did not work: a new program for the next piece whenever the memory of one had grown beyond 8 MB. Browsers give the memory of the old one back only much later, so the page took
60 to 160 MB more, and sometimes longer. With one program that stays and has a limit for each piece a page takes 20 to 35 MB more, of 260 to 300.

Not tried: phones, Firefox.

### The packer that guesses, in the plugin

Once faces took less than half of the time, there was room for the light packer (`Guesses.java`). It packs level 0 only, and only files that then take a block of 4 kB less. Whole
maps on the disk, in blocks of 4 kB. The planet was packed again from the files of 0.1.5:

| | A city | A planet |
| --- | --- | --- |
| Tighter gzip | 48.7 MB | 80.7 MB |
| Now | 42.5 MB | 62.2 MB |

In the city 739 of 1,568 files stay in gzip, on the planet 19 of 2,048. All 3,616 come back to the byte in Java, with the program and with the script, and get the same faces.

Reading a guessed file takes 5.5 ms in the city and 3.7 on the planet, instead of 0.7 and 0.6 for gzip (Node on an M4, with the runs laid out and the checksum). Finding its faces takes 7.0 and 4.6 ms
either way. Until nothing in the picture is missing any more, on an M4, six steps of a visit together, the middle one of five visits, of three to seven with a line of 50 Mbit/s:

| | Before both | Faces in WebAssembly | And guessed files |
| --- | --- | --- | --- |
| Chrome, a city | 1159 ms | 1073 ms | 1128 ms |
| Chrome, a planet | 954 ms | 933 ms | 931 ms |
| Safari's engine, a city | 1106 ms | 1022 ms | 1075 ms |
| Safari's engine, a planet | 977 ms | 838 ms | 848 ms |
| Chrome, a city, 50 Mbit/s | 2070 ms | 1980 ms | 2022 ms |
| Chrome, a planet, 50 Mbit/s | 1916 ms | 1787 ms | 1791 ms |
| Safari's engine, a city, 50 Mbit/s | 2282 ms | 2227 ms | 2159 ms |
| Safari's engine, a planet, 50 Mbit/s | 2153 ms | 2036 ms | 2008 ms |

So it gives back a part of what the faces won in the city, and nearly nothing on the planet. A visit as a whole is quicker than before both, but moving on by one screen close to the ground in the city is
slower in most of these runs, by 5 to 25 ms: 208 ms instead of 182 at worst (Chrome, 50 Mbit/s), where the faces alone took 160. A page takes about 10 MB less than with the faces alone, and 5 to 10 more than before both.

Where a browser forbids WebAssembly, the script takes 9 to 13 ms for each guessed file, on top of the 13 to 18 that its faces take there. Such visitors wait longer than before.

In Java, packing and checking a file takes 9 to 12 ms, at worst 85, while there is nothing to draw. A change has to read the old file first, which takes 5 to 6 ms instead of 0.7.

A Paper server took over the city of a version with gzip in under two minutes, and went on after a kill. The released 0.1.5 does not know these files, but draws such a map anew by itself.

What did not work:

- Laying out all columns while reading: a page took 55 MB more. Only this row and the one before are laid out now.
- A program of its own for reading: each worker had the memory of both.
- Looking for the smallest gzip of every file first: that takes far longer than guessing, and is not needed where guessing is ahead (`SMALLEST` in `PieceStore`).

### Packing files tighter in less time (January 2027)

Making files small after a drawing took one thread about 185 s for the city of 6 km, four fifths of it in `Squeezer`. Two changes went in, which cost no bytes: `findParts` only looks at the codes that each
stretch has, and files of level 0 stay guessed without a look for a smaller gzip from 90 % of the blocks that the gzip of Java takes, not from 80. Every second file of the city of 6 km took 50 s instead of 69 and every eighth of one of
18 km 99 instead of 134. Of these 3,949 files one is another than before, and 63 bytes smaller.

These were tried on 368 files of the city of 6 km and did not go in. Times are shares of that before, bytes what all files take more:

| | Time | Bytes |
| --- | --- | --- |
| Only the quicker `findParts`, as it went in | 75 % | 0 |
| 6 rounds instead of 8 | 67 % | +0.017 % |
| 4 rounds, parts looked for every third | 59 % | +0.056 % |
| Ending once a round saves next to nothing, in three steps | 63, 58 and 55 % | +0.017, +0.030 and +0.046 % |
| Looking for parts in each round | 90 % | -0.011 % |
| The same, with only 6 rounds | 77 % | +0.019 % |
| Giving up early on places for parts that look bad | as before | 0 |
| Starting with the prices of the file before | not looked at further | +0.7 to 0.9 % |

None of these changes how many blocks of the disk the map takes by more than one. Ending early went in a little later (`Squeezer.WORTH_IT`), where a round saves less than one of 2000 bits.
On its own that search took 17 % less time for 0.02 % more bytes. All of the packing took 12 % less for every fourth file of the city of 6 km and 9 % less for every sixteenth of the one of 18 km, with 0.04 and 0.01 % fewer
bytes, as another choice between two ways of packing made up for it.

Not tried: phones, Firefox, Safari itself.

## Leaving out buildings that others hide (December 2026)

A graphics chip can be asked whether anything of a piece is seen (`ANY_SAMPLES_PASSED_CONSERVATIVE`). Measured in Chrome at 3200 x 1800
with the most detail, in a city with 1.2 to 2.9 million faces in the picture. "Best" leaves out every call that shows nothing, as if
that were known beforehand and for free:

| View | Faces nobody sees | Now | Best | With the questions alone |
| --- | --- | --- | --- | --- |
| Down in a street, 120 blocks away | 49 % | 14.5 ms | 10.5 ms | 17.6 ms |
| Along the roofs, 400 blocks away | 24 % | 13.7 ms | 12.6 ms | 16.6 ms |
| From above at an angle, 400 blocks away | 8 % | 14.2 ms | 13.4 ms | 17.6 ms |
| The city, 1500 blocks away | 7 % | 10.1 ms | 10.9 ms | 14.1 ms |

Why it was left out: asking about every piece costs more than knowing the answers saves. The answers also come frames later, so
buildings would be missing for a moment whenever somebody turns. Asking about a few pieces in each frame costs less, but makes them
appear later still.

What would change this: WebGPU, where the chip can decide by itself what it draws.

### The rough city behind walls (January 2027)

What nobody sees was not missing this time, but drawn by the rough city of level 3, which is in memory anyway, so that answers may come late. It worked, and the picture stayed the same while the camera stood still.
The code is on the branch `rough-behind-walls`.
Measured on an M4 in Chrome:

| View | Faces nobody sees, laptop | The same, phone |
| --- | --- | --- |
| Streets | 54 and 72 % | 44 and 51 % |
| On the ground | 60 % | 41 % |
| At an angle, 300 blocks away | 18 % | 32 % |
| At an angle, 900 blocks away | 7 % | 6 % |
| Flat | 2 % | 2 % |
| Straight from above | 0 % | 0 % |

Why it was left out: it gained too little for 285 lines that every change to the city has to keep in mind.

- Along a street a picture took 22.3 instead of 23.6 ms, and 13.4 instead of 13.9 while turning. Flat and at an angle it took 0.1 ms more, and on a phone 0.3 of 6.6 ms less in the street.
- The process of the chip had 1,027 instead of 1,155 MB, but only as long as somebody went to and fro in the same street. After two minutes through three streets it was 1,189 instead of 1,246, and 1,168 instead of 1,185 once the camera stood still:
  a browser keeps the memory of whatever was drawn once, and what is hidden comes into sight sooner or later.
- On a phone with the processor four times slower, the slowest picture while the first player came near took 19 to 25 ms instead of 11 to 12.
- At 150 blocks a second up to 412 of 1.3 million pixels showed the sky where buildings stand, and a rough building stood before real ones in up to 3.4 % of a picture.

| Idea | What happened | Why it was no help |
| --- | --- | --- |
| Leaving hidden pieces out with nothing in their place | Streets took 12.0 and 8.8 ms, 7.8 and 6.6, and on a phone 4.0 and 3.1, if all answers were known beforehand | With real answers at best 23 of 120 pictures of a flight through a street had a hole, and then only 16 % of the faces were gone. |
| All of a rough piece instead of only its squares behind walls | Nothing was gained | It draws up to 64 squares where one is needed. |
| Only what is far away, in rough cells already | 0.9 ms less along a street, without a wrong pixel | Nothing was gained anywhere else. |
| Larger boxes for what stands near | Safer | Along a street 254 instead of 581 thousand faces less, and at 150 blocks a second none. |
| Keeping everything as it is while something is closer than 2.5 or 6 blocks, instead of 1 | No fewer wrong pixels | At 150 blocks a second nearly nothing was left out any more. |

## Other ways to join the faces of cells (December 2026)

From some way off, faces of cells become one also where the cells look different, and each pixel finds the look of its cell. In two
maps that leaves 61 to 75 % of the faces, which take 92 to 99 % of the memory on the graphics chip. When this was measured, on an M4 with the
city, at 3200 x 1800 pixels unless it says otherwise, cells still had dark corners as real blocks do. They have none any more
("More true colours from afar" below), so more faces are equal by themselves:

| Idea | Outcome |
| --- | --- |
| Join all faces that lie side by side, whatever it takes | 5 to 17 % fewer faces still, but 1 to 3 % more memory than without joining |
| Two bytes for the look of a cell, with a list of looks for each piece | 1 to 7 % less memory in theory, for another look into a texture at each of the four places. Not built |
| One place for each pixel instead of four | 1.7 ms less from 900 blocks away, but 4 % more flicker |
| Two places | 0.7 ms less, and still more flicker than with four |
| Reading only one cell when all four places lie in the same | Nothing, or slower: the question costs what it saves |
| Dark corners of cells, worked out for each pixel | 0.5 to 1.1 ms more |
| The four places in a loop | 0.2 to 0.6 ms more than all at once |
| Lower precision for colours (`mediump`) | Nothing in Chrome |
| Not joining tops that wear a picture | Up to 0.4 ms more at 1600 x 900, no quicker at 3200 x 1800 |
| Walls larger than their cells by a little, as tops are | Hardly any more gaps closed, and a little slower |

## Letting the canvas smooth edges

A canvas made with `antialias` smooths edges by itself, so `film.js` would not be needed. On an M4 with 3200 x 1800 pixels that
saved 0.3 to 1.2 of 7 to 15 ms for each picture when each one was waited for, as `view.bench` does. With pictures in a row it
saved 1.3 to 4 of 6 to 13 ms, so it may help computers that cannot keep up. In rough readings the browser then kept 220 to
450 MB more while the page sleeps, which is why it was left out. What would change this: measurements on a slow computer.

## WebGPU

A trial drew blocks and cells in small groups of faces, and the chip itself left out the hidden ones. On the same M4, only with
those two:

| View | WebGL now | WebGL, smoothed by the canvas | WebGPU | WebGPU, without what is hidden |
| --- | --- | --- | --- | --- |
| Down in a street, 120 blocks away | 11.9 ms | 7.9 ms | 8.0 ms | 5.9 ms |
| At an angle, 400 blocks away | 13.3 ms | 9.3 ms | 10.1 ms | 10.7 ms |
| Along the roofs, 400 blocks away | 12.4 ms | 8.6 ms | 9.0 ms | 7.1 ms |
| The city, 1500 blocks away | 10.2 ms | 7.9 ms | 7.1 ms | 7.8 ms |
| From straight above, 1500 blocks away | 5.8 ms | 4.5 ms | 3.5 ms | 3.9 ms |

These are pictures in a row. Why it was left out: the page took 2.0 instead of 0.85 seconds to load, leaving out what is hidden
made small holes, and WebGL would have to stay for browsers without WebGPU, so everything would have to be written twice. What
would change this: a clear gain on a weak laptop or a phone, where it has not been tried.

## All scripts of the page in one file (December 2026)

The first picture needs about 60 scripts. A trial put them into one file and started them from there. Time until the first
picture of a first visit in Chrome, with the city:

| Line | 60 files | One file |
| --- | --- | --- |
| http, 150 ms away, 5 Mbit/s | 2272 ms | 1080 ms |
| http, 30 ms away, 50 Mbit/s | 522 ms | 251 ms |
| https, 150 ms away, 5 Mbit/s | 1113 ms | 991 ms |
| https, 30 ms away, 50 Mbit/s | 268 ms | 260 ms |

Why it was left out: https comes with HTTP/2, which sends many files at once, so there is little to gain. The scripts of
modules would have to be rewritten as well, and errors would no longer name the file they come from. Whoever measures this
with a test certificate has to make Chrome trust it. Otherwise Chrome keeps no files, and one file looks much better than it is.
What would change this: many servers that stay on plain http and have visitors from far away.

## Keeping changed files in memory until a place is quiet (December 2026)

A prototype wrote about 98 % fewer files and needed 21 to 35 % less of the processor while people build. It was left out: the
memory it needs grows with the number of places where people build, a limit for that makes it more complicated still, and after
a kill more would have to be drawn again. Since the map draws at leisure while nobody has it open, there is also less to gain.

## More true colours from afar (December 2026)

The map from afar was compared with the same picture made of real blocks everywhere, 1200 x 675 pixels, in a large city. The
numbers are the mean difference of red, green and blue (root of the mean square), 900, 1800 and 2600 blocks away. What went in took
it from 26.5, 19.9 and 16.4 to 24.4, 17.1 and 13.2. Snowy mountains 700 blocks away are too light by about 6 of 255, which is 3 more than
before. Looking at the four neighbours of each block took a tenth of the time to build a patch. That is won back elsewhere: `CoarseCells` goes through
the deep of the sea, high air and what is hidden in large steps, and `Skin` works out only what changed. These did not go in:

| Idea | What it would bring | Why it was left out |
| --- | --- | --- |
| The shade in the corners of blocks also in the pictures of level 1 | 0.3 at 900, 0.1 at 1800, nothing at 2600 | The map would take 4.5 % more, level 1 alone 22 % |
| All tops of level 1 darker by 3 % instead, which is right on average | 0.3 at 900, 0.1 at 1800, nothing at 2600 | Beaches, lawns and snow have no corners. There one saw a line where real blocks end, and another where level 2 begins, and both moved with the camera |
| Light from the south and east in the pictures of level 8 and up, so that hills stand out. It was there before | Half of it: the same at 900 and 1800, 0.1 worse at 2600 | With the shade of real blocks hills stand out as well |
| How open the corners of a cell are, for its sides | Nothing: real blocks are as light on average beside a closed corner as beside an open one. On cliffs of plain rock steps show less without it: the contrast within 8 x 8 pixels is 13 to 20, before it was 15 to 24, and with real blocks it is 14 to 21 | It is no longer in the faces, so there are up to a seventh fewer |
| Other colours for fields | Only looked at, not measured | From above one sees the soil between the crops, and at an angle only the crops. One colour for each block cannot be right for both, so from above fields are too yellow, and at an angle near by too dark |

## Open air below something wide that floats (December 2026)

Below a platform or a ship in the air there was a black block that reached down to the ground: from 41 blocks wide in the rough cells of
levels 1 and 2, and from 61 in real blocks. From afar it was a tower. Daylight goes only 20 and 30 blocks into whatever has a roof, and what lies
beyond counts as the inside of a building or a cave.

What went in: `OpenAir` looks at whole sections, 16 x 16 x 16 blocks, of nothing but air. One that is below something else lies in the open when
others like it lead from there to the sky beside. It looks at the whole patch and the 32 blocks around it, which is one number for each of
400 chunks, so it takes about a hundredth of a millisecond. Closed halls and caves stay closed, also with doors and windows.

These stay black:

- A gap without a whole section in it. Up to 15 blocks high that is always so, from 31 on never, and in between it depends on the height above sea level.
- Below something on posts that stand in every chunk, as a house on stilts, or with walls there.
- Where no chunk beside it has the same whole section of air, as between towers that stand close together.
- Along the edge of a patch, below something that covers all of the 64 x 320 blocks that both patches there know. So it has to be about 290 blocks long. Nobody knows
  there whether it is a hall, so it counts as one. A large hall with an open front is closed there too when its front is further away.
- Below something wide in a world with a roof, as the Nether. All of it is a cave.
- Below something over the void, unless the world is of the kind `floating`.

Tried and left out:

- All air stays open that is at least 12 blocks high between something above and something below. That also opens every high hall that nobody can see
  into. In a piece of a large city level 1 took 3.4 % more, level 2 5.9 % more and the whole map 0.8 % more. Neighbouring patches also differed at their
  edge, as neither knows all the light of the other.
- Every whole section of air above the sea counts as open. It is simpler, but the roofs of closed halls hover from level 3 on, and nothing below the sea gets better.
- Each patch opens what it finds on its own. When the open front of a hall is far away, one patch opens its part and the next does not, and one sees through the
  ground at the edge between them. In a made-up city with many large halls 37,600 of 10 million cells at the edges were air on one side only. As it is now 860 are, mostly near the
  corners of patches, where four of them meet.
- Daylight that goes further. It needs more land around each patch, so more memory and time for each, and only moves the limit.

What would change this: nothing cheap for the first two, as looking at smaller cubes means unpacking what is left packed now.

## Less of the land from afar in memory (January 2027)

The view from afar (levels 3 to 6) and all heights stayed in memory: 68 MB in a world of 20,000 x 20,000 blocks full of land, and 468 MB with 80,000 x 80,000. Only the thread that draws needs these levels,
so by now they come from their files while something is drawn, a few at a time. The heights have to stay, as plugins may ask for thousands of them in one tick and must never wait for the disk.
They are packed: 4 x 4 spots have a head with the lowest of them, and then each spot has a number of just as many bits as those 16 need. That takes 5 MB and 72 MB. Where most of the land is sea, 80,000 x 80,000 blocks take 7 MB instead of 459.

Measured on an M4 with the hills, woods and seas of a real map laid side by side, 20,000 x 20,000 blocks. Heights of 64 x 64 spots, roofs and ground, take 8,192 bytes as they are:

| | Bytes | One height, side by side | Far apart |
| --- | --- | --- | --- |
| As they are | 8,192 | 3.8 ns | 9.4 ns, and 16.0 with 40,000 x 40,000 blocks |
| Packed, as it is now | 2,800 | 6.9 ns | 12.5 ns, and 13.2 |
| Heads for 8 x 8 spots, and smaller ones for each quarter of these | 2,400 | 10.3 ns | 17.5 ns, and 19.5 |
| gzip | 2,190 | has to be unpacked as a whole | |
| The least that any code of single numbers could take | 1,640 | the same | |

Left out:

- Working out the ground from the roofs around it when somebody asks. It would save a third of what is left, but looks at 81 heights each time, so by our estimate one answer takes 0.3 to 0.6 thousandths of a millisecond.
- Heads for 8 x 8 spots. They take a seventh less memory, and half as long again for each height.
- Codes whose numbers have no fixed length. They save up to 40 percent, but nobody can look up one height without unpacking many.
- Heights in a file that the system maps into memory. The map on disk must not grow, and a height that is not in memory right then waits for the disk.
- Bringing heights back from the files when somebody asks. The first question for each place would wait.

What it costs: a patch that is drawn again and comes out the same, such as after a new pack that changes nothing, took 0.02 ms here while all was in memory. Now it takes about 0.3 ms, measured on a Ryzen 5 5600.
Before two changes it was 0.62 ms: files from afar are now drawn with the next save instead of after every few patches, and nobody looks up heights again that cannot have changed.
With twelve threads at work that save then drew for about 1,100 patches at once, which held up the drawing for 0.1 to 0.3 seconds. Left out for the rest:

- Keeping more files in memory. Patches are drawn in rings around the middle, and a ring 40,000 blocks away from it crosses about 320 files of level 3, by our estimate 29 MB. It would save a tenth of a millisecond.
- A number for each patch that tells whether it is the same. It would have to be read or worked out at each start.
- Not looking at files from afar at all when a patch stays the same. After a kill they may be behind, and a whole drawing is what puts them right. To leave that out, each old map would need all its files checked once, and a note that says so.

What would change this: nothing that is known. The heights are less than 3 bytes for each chunk of 16 x 16 blocks.

## More for very large worlds (January 2027)

The map had a limit of 40,000 blocks from its middle. Without it, an area of 196,608 x 98,304 blocks was tried: 294,912 patches and, once all is drawn, 1.8 million files. What grew badly went in: patches
without any land are passed instead of drawn, the book of files takes 25 MB instead of 195, pages get the list of files in parts (272 kB instead of 1.9 MB after each change), and the notes of chunks are written less
often. Times are from a Ryzen 5 5600.

Left out:

- Notes of chunks (`chunks.gz`) of which only the changed parts are written. At this size they take about 300 MB, and 1.6 s of the thread that draws each time. At most every 25 minutes that is 17 GB a day while somebody builds
  all day, and nothing changes for worlds up to about 64,000 x 64,000 blocks. Parts in files of their own would need an order for kills that spans many files. That is worth it only for somebody with such a world and a disk that wears out.
- Saving the heights packed, for a quicker start. After a start the land from afar is worked out again from 18,432 files of level 3, which takes about 20 s of processor time. A file of the packed heights would by our estimate be 70 MB more to write with each save, where a third is land,
  and has to be thrown away after each kill, as it may be older than the files.
- Lamps, signs and other details that learn from the region files which chunks changed: they look at the times of all 73,728 files once a minute. That was not measured at this size with all files there.

What would change this: a server that runs such a world for good.

## Reading saved chunks with the server's own code (December 2026)

A trial let the server read its region files instead of PrettyMap's own reader. "Unpacks" means that the server finds and unpacks a chunk and PrettyMap
reads what is in it. "Does everything" means that the server makes its own chunk of it, as when it loads one. Each drew the same new map of 476 patches on a Paper
server with 3 GB on a Mac, without players. These are the medians of three runs:

| | PrettyMap's reader | The server unpacks | The server does everything |
| --- | --- | --- | --- |
| Until all is drawn | 86.8 s | 82.6 s | 124.6 s |
| Time of the processor | 80.7 s | 78.5 s | 142.7 s |
| Memory asked for in all | 8.4 GB | 11.2 GB | 87.0 GB |
| Most memory of the server at once | 1,376 MB | 1,426 MB | 2,005 MB |

With ten players flying around, ticks took 11.7 to 12.2 ms on average with each of them, and also with no drawing at all.

Why it stayed out:

- Letting the server do everything is slower and needs ten times the memory.
- Letting it unpack brings no clear gain: the three runs took 81 to 92 s, and those with our reader 85 to 88 s. It also needs names from inside the server that change between versions, and is risky: when a thread is interrupted while it reads, Java shuts the
  file, and the server loses what it still had to save there.

What went in from this trial: reading the chunks of the next patches ahead on two other threads, with PrettyMap's own reader (`ReadAhead`). That took 51.4 instead of 86.8 s. Our reader
also learned to read chunks that are packed with LZ4.

## Smaller savings that were not worth it (December 2026)

Measured on an M4.

| Idea | What it would save | Why it was left out |
| --- | --- | --- |
| Ending the workers of the page while it sleeps | 60 to 95 MB in the browser | The first move afterwards would wait for new ones. |
| Packing the lamps seen from afar, `light/1`, as small as the others | 12 to 16 kB of a map of 49 to 79 MB | In Chrome these files took 2 to 7 % longer to unpack on average, which is up to 8 millionths of a second. |
| Packing `blocks.txt` | 0.9 of the city's 49 MB, once | When this file is lost, every piece of level 0 shows wrong blocks. Plain lines are the safest. |
| Comparing markers less often | 1.6 ms a minute for 5,000 shops, off the main thread | There is nothing to gain. |
| Room for only those layers of a patch that light comes near | 21 % of the layers on average, in two made-up cities of 6 and 18 km | While new land is drawn, the room is made for the tallest patch, and there it saved 15 % and nothing: many patches have a hole down to the bottom of the world. |
| Showing the land from afar less often while new land is drawn | About 1 of 112 ms of processor time for each patch, in a made-up city of 18 km at 400 % | Less than what other things on the computer changed from one turn to the next, and pages would see new land later. |
| Drawing a patch again for its first head at once, and for the others after growing pauses | Nothing | The same skin stands in many patches, so nearly each skin was the first one somewhere: 472 drawings for 151 skins in 90 s, where there had been 269. Now each head is named from the start, and a skin that comes draws nothing. |

## Less work on the server's main thread (January 2027)

Measured on an M4, with stand-ins for a server and for what other plugins have. How modules share the main thread now stands in [how it works](how-it-works.md).

| Idea | What it would save | Why it was left out |
| --- | --- | --- |
| Loading what modules need in the tick of the start ahead, on another thread. What they need later, such as when the first page opens, is loaded ahead (`ClassesAhead`) | About 5 ms of the one tick of 20 to 60 ms in which they start | Nobody can play in that tick yet, and the gain was smaller than the difference between two starts. |
| Reading only those towns that an event of Towny names, as with claims and warps | 1.6 to 2.5 ms a second with 2,000 towns of which one changes each second, and 4 to 9 with 20,000 (on a Ryzen 5 5600). Ticks would not get shorter | Many changes touch two towns or a whole nation, and the event names one. What it does not name would show up to a minute later. |
| Asking PlayerWarps for its warps bit by bit | 3 ms of one tick with 30,000 warps | It only gives a copy of all of them. |

## Many visitors at once (January 2027)

Measured with 512 MB of heap on an M4, on the files of a city of 6 km across, with up to 500 open pages and 50 first visits at the same moment, over HTTP/1.1 and HTTP/2,
with and without https. What went in: news are packed once for all pages, Jetty keeps less for each connection and after a crowd, markers are packed while they are written
down, and answers that nobody takes may not fill the memory.

| Idea | What it would save | Why it was left out |
| --- | --- | --- |
| Keeping the last pictures of signs, texts and banners | 9 ms and 2 MB of garbage for each further visitor who comes close to the same 32 signs | What somebody wiped off a sign has to be gone at once. Finding that out takes the same reading of the world that it would save. |
| Sending files in small parts instead of reading them whole | 40 % of the garbage of a first visit, 2 of 5 MB. Nothing one could measure in time | Most files are smaller than such a part. The others would have to stay open, up to 128 for each connection, or somebody has to notice that a file was exchanged meanwhile. What slow visitors hold is small without it, as a file is only read once there is room for it. |
| Keeping files that many ask for in memory | By samples about a tenth of the 70 millionths of a second that a file takes | The system keeps them already. The rest of that time is Jetty and https. |
| Packing markers in parts, so that a change packs only its own part anew | Up to 95 ms for the next visitor after a change, with 50,000 markers that are all shown at first | It takes 12 ms with 5,000. Pages that are open get only what changed, and hidden layers are not in that file. |
| Refusing only what waits on the connection that was cut off, and letting each connection have all that its address may have | Nothing: with three connections of a school that take nothing, 20 others waited 29 s for the first picture, with a limit for each connection 1.5 s | Whoever takes nothing comes back and fills the same room again. |
| One thread that writes the news to all pages, instead of one light thread for each | Not measured: less than the 8 to 12 kB that an open page takes in all | One page that takes nothing would hold up all others, unless every writing goes on by itself later. |
| Noticing sooner that a page has gone | Up to 40 seconds of 12 kB each | It takes more messages to all of them. |
| Working out what `index.html` brings along only after a change | About 0.1 ms and 40 kB for each visitor, 1 % of a first visit | It depends on the settings, all worlds, their lists and what modules say. Forgetting one of them would show an old map. |
| Drawing several previews of links at once | 4 wait at most now, and others hear that the server is busy | A chat asks once, and the pictures are for the time when the server has nothing better to do. |

## Smaller savings on the page (January 2027)

Measured on an M4 in Chrome, in a city with 3,000 claims.

| Idea | What it would save | Why it was left out |
| --- | --- | --- |
| Working out the heights below areas only where something was built | 1.6 ms for each change of the map with 5,000 areas, 0.1 ms with 3,000 claims alone | A change comes every few seconds at most, and no frame came late because of it. |
| Reading the size of the canvas only when the window changes | Nothing | The page lays itself out once in each of these frames anyway, as the coordinates below the mouse change. |
| Handing over many small textures as one, to save memory of the graphics chip | About 45 of 250 MB, going by what the system says | The faces of a piece would have to move whenever another one goes. |
| Telling the coordinates below the mouse ten times a second instead of with each picture | 85 of 121 layouts in four seconds, 0.3 of 12 ms for each picture on a phone's screen with the processor six times slower | Phones show no coordinates any more, and on a large screen no time was gained. |
| Not working out the coordinates on phones, which do not show them | 60 of 280 kB of garbage for each picture while flying low | No time: 4.7 ms of script with them and 5.0 without, on a phone's screen with the processor four times slower. |
| Reading the numbers of `shapes.json.gz` by hand straight into arrays | 20 MB of garbage in one worker | It took 60 to 130 ms instead of 17 to 27, as nothing is as quick as `JSON.parse`. A worker that ends afterwards gives back the same memory. |
| One copy of the tables of blocks for all workers | 8 MB | Browsers allow shared memory only to pages with two more headers, and those would shut out pictures and scripts from other websites that owners may have added. |
| Giving the pictures of blocks back once they are on the graphics chip | 1.5 MB | When another resource pack comes while the first one is still being read, they would be missing. |

### Seeing that the screen shows more frames again

When a battery or a game allowed only 30 frames a second and then no longer does, the page has to notice, or it stays at 30 to 40 frames with more detail than the chip can draw. With people in the picture it may never rest, and only a rest shows for certain what the screen can do.
Measured with made-up frames: 100 chips of different speed, which somebody uses for 40 seconds after the limit is gone, with people walking in the picture. Before, half of them stayed below 50 frames for more than 35 of these seconds. Now it is 12. In a real browser it needs somebody to look at the people for some four seconds: with pauses of 1.3 seconds it did not notice within half a minute.

| Idea | Seconds below 50 frames | Why it was left out |
| --- | --- | --- |
| Taking the quickest six frames in a row as what the screen can show | 31 | Frames that come unevenly cost detail: with 30 frames a second and one pair of 20 uneven, only 22 of 40 visits ended with all detail. Before and now it is 40. |
| Only the mean of each look, without whole pictures between those where only people move | 35 | Browsers mix both all the time, so a look was never long enough. Such a chip shows 35 to 40 frames a second, which is too few to tell from uneven ones. |
| Counting how many frames come after a single one of the screen while the city is drawn | 35 | It helps only some chips, and screens that jump between 30 and 60 frames end with 1.8 instead of 3.0 blocks of detail. |
| Believing a mean that is only a quarter higher, when most frames come after a single one of the screen | 7 | In a browser it noticed sooner, but screens that jump between 30 and 60 frames end with 2.7 instead of 2.8 blocks. |
| Four looks in a row instead of six | 7 | The same screens end with one percent fewer blocks, seen only after 20,000 visits. |

### What the graphics chip needs while something moves

On a Mac the browser's process for the graphics chip takes about 1 GB while somebody roams a city, and only 250 MB of that are the pieces. Chips that draw in tiles, as in all newer Macs, iPhones and most phones, first
write down every corner that is not cut away. That was 296 MB for 1.5 million faces and about 400 for 3.5 million, 35 to 70 in the view of a phone. It is gone 10 to 30 seconds after the last picture. Cards in other computers do not have it.

- Handing less from the corners to the pixels. Even with nothing at all, so that everything is black, it was 240 instead of 296 MB. Only the cells: 11 MB. They could work their place out from how far away a pixel is, but every pixel would pay for that.
- Other ways to hand over the faces: in one call, in two, or through a buffer. All three kept 94 MB of copies, which were gone after 6 seconds.
- Giving the film back in another way, as with `finish` or some time later. Nothing changed.

What went in: a page that nobody looks at keeps only what is in its picture, and the rough city on all sides. After 30 seconds the process has 105 instead of 309 MB of textures, and 61 instead of 122 in the view of a phone.

- Letting go of the rough city as well: 18 MB less, 13 on a phone. Whoever came back and moved the map at once saw sea, often in the whole picture, until the files were there: 300 milliseconds with a network that takes as long.
- Keeping the rough city without the pictures it wears: 8 MB less, 3 on a phone, but its pieces are drawn with them.
- Letting go also of the land that was left behind while somebody goes on: 88 MB of textures, but only about 60 MB of the process on a laptop, and nothing on a phone. Whoever came back waited 250 to 284 ms until it was sharp again, and 50 to 184 on a phone.
- Waiting with the next picture until the chip has done the last one, so that only one is under way: nothing gained.
- Two instead of four points for each pixel to smooth edges: about 110 MB less, but edges look worse.
