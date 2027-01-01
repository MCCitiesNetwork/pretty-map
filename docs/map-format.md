# The files of the map

Everything the page loads lies in `plugins/PrettyMap/generated/map/`, or in `map-folder`, as plain files packed with gzip.
Only some files of level 0 are packed in [a way of their own](#the-guessed-way), though they are named `.gz` as well. The files of the levels are
always up to date there. `list.gz` is some minutes old, as the plugin answers for it from memory. `shapes.json.gz`, `textures.gz`,
`props.gz`, `rough.gz`, the files of level 7 and those in `list/`, `tops/`, `heads/`, `banners/`, `signs/` and `texts/` are nowhere on disk. A web server in front
has to pass all of those on, and everything with `from=` in its address.

`rough.gz` holds two heights for each square of 8 x 8 spots of 8 x 8 blocks: the highest roof of each, and then the lowest ground.
`tops/<x>_<z>.gz` holds the exact heights of 64 x 64 spots, first roofs and then ground; x and z are blocks divided by 512.
`tops/<x>_<z>,<x>_<z>.gz` holds several of them one after the other, at most 32. Places beside the map are all 0.

Pages keep `rough.gz` and only those places that they need: where the camera is, and where markers lie on the ground.
All exact heights together would be 2 MB for a small world, and 600 MB for one of 196,608 x 98,304 blocks. All numbers are little endian.

## Worlds

`map/` itself holds the shapes that all worlds share, and the map of the first world that was ever drawn; `world.txt`
says which one that is. Every other world has a folder of its own, `map/worlds/<name>/`, with the same files. A world
is named after its key: `the_nether`, or `plugin.arena` for `plugin:arena`. `map.json` lists the worlds in the order of
the settings, with the `folder` of each, its `half` width and length when it is no circle, how it lies on a `globe` if it does, how it looks at `start` (x, z, blocks across the shorter side of the window, and
how far the camera leans in degrees) and its `kind`:

- `land`: land and sea under an open sky
- `roofed`: drawn as if the roof were lifted off
- `floating`: islands with nothing below and no sea

## Levels

| Level | One cell is | One file covers | What a cell holds |
| --- | --- | --- | --- |
| 0 | 1 block | 128 x 128 blocks | the number of the kind of block |
| 1 | 2 blocks | 256 x 256 | a colour |
| 2 | 4 blocks | 512 x 512 | a colour |
| 3 to 6 | 8 to 64 blocks | 1024 to 8192 | a height and a colour for the whole column |
| 7 | | 128 x 128 | no cells: what stands there without being a block, such as furniture |
| 8 to 11 | | 512 to 4096 | no cells: pictures that levels 2 to 6 wear on top |

The file `<level>/<x>_<z>.gz` starts at block `x * 128 * 2^level`, and likewise for z. Level 7 lies as
level 0 does, level 8 as level 2 does, and 9 to 11 as 3 to 5 do. On the disk all files of level 7 are in a single one, [`props.log`](#files-only-the-plugin-reads).

## One file

Four lengths in bytes, four bytes each, and then four pieces: north-west, north-east, south-west, south-east. A length
of 0 means there is nothing. A piece is 64 x 64 columns, with one more column on each side that repeats what its
neighbours hold, so that the page never has to wait for them.

## A piece of level 0 to 2

| Bytes | What |
| --- | --- |
| 2 | the lowest layer, counted from height -64 in cells |
| 2 | the number of layers |
| 2 | the number of kinds |
| list | the kinds, in the order they are first met |
| list | how many runs each of the 66 x 66 columns has, west to east, then north to south |
| list | how long each run is, from the bottom up; the last run of a column is left out, as it fills what is left |
| list | the kind of each run, as its place in the list of kinds |

A list holds two bytes per number: first the low bytes of all numbers, then the high bytes of all. That packs better
than pairs.

At level 0 a kind is a line of `blocks.txt`, counted from 0, and `shapes.json.gz` says how it looks. At level 1 and 2
it is a colour plus 1, with five bits each for red, green and blue, and 32768 more when it is water. It is the colour of the
sides that can be seen, as tops wear a picture. The highest cell of a column is 1 when only its top can be seen: should a side of
it show after all, that wears the picture too. Three numbers mean the same everywhere:

- 0: air
- 65534: air in a room, seen only through glass
- 65535: hidden, never seen from outside

### The dense way

The above is the plain way, in which pieces are drawn. While there is nothing to draw, the plugin writes them in another
way that says the same and packs to between two thirds and four fifths. Pages read both, and a file may hold both. A dense piece has 65535
where a plain one has its number of kinds.

Most columns are like the one to their west or north, only higher or lower. So the hidden cells at the bottom of a column
count as its floor, and the air at its top goes without saying (unless the column has nothing else). What is left are its own
runs. A kind of run is a kind of cell, a length, and whether it is the last of its column.

| Bytes | What |
| --- | --- |
| 2, 2 | the lowest layer and the number of layers |
| 2 | 65535 |
| 2 | the number of kinds of run |
| numbers | the kind of cell of each, as the difference to the one before |
| numbers | twice the length of each, plus 1 when it is the last of a column |
| 4356 | a mark for each column |
| numbers | how much the floor differs, for the columns whose mark leaves that out |
| number | how many runs follow |
| 1 for each | the place of each run in the list of kinds of run, for the columns that are not like another |
| rest | the second bytes of those places that need one |

These numbers have seven bits per byte, as in the changes below. A mark is 0 for a column with its own runs, 1 for one
like its western neighbour and 2 for one like its northern neighbour. Three times the difference of its floor is added: twice
the way up, or twice the way down minus 1. When that does not fit below 249, the mark is 250, 251 or 252 instead. The floor
counts from the column it is like, and otherwise from the western one, or from the northern one at the western edge.

With up to 256 kinds of run, each place takes one byte. With more, the last few values say that another byte follows:
as many as are needed, which is (kinds - 256) / 255, rounded up. The first one stands for the 256 places after those with
one byte, the second for the next 256. Those that come most often are in the first part of the list. Both parts are
sorted by kind and length, and the differences start anew in the second.

### The guessed way

While there is nothing to draw, a file of level 0 is also packed without gzip, and stays that way when it then takes at least one block of 4 kB less on the
disk. That is so for half of the files of a city and nearly all of open land. Such a file begins with four letters of its own, and gives back the plain pieces to the byte:

| Bytes | What |
| --- | --- |
| 4 | the letters `LMG1` |
| 4 | the CRC-32 of all that follows |
| 4 | the length of the guessed columns |
| 2, 2, 2 for each piece | its lowest layer, its number of layers, and the length of its rest. All 0 when there is no such piece |
| | the guessed columns of all four pieces |
| | the rest of each piece: what comes after its cells in the plain way |

The pieces share the columns around them, so together they are one square of 130 x 130 columns, from the lowest layer of all to the highest. Whoever
reads goes through it row by row, each column from the bottom up, and guesses what comes next from the columns to the west and the north, which are there
already. The file only says whether each guess was right:

1. Is a whole stretch of columns like those to its north?
2. Is this column like the one to its west, north, north-east or north-west?
3. If not: do the cells go on as below, as far as they do in all four of these columns?
4. If not: is this cell the one that came the last time between the same neighbours? Or one of up to five others from beside it?
5. If not, the number of its kind follows, or the kind itself when it is new.

Each answer takes the less room the more likely it was, down to a fiftieth of a bit (a range coder). How likely it was is learned on the way, from the
answers to the same question in two kinds of surroundings. Reading has to learn the very same, in whole numbers only. `Guesses.java` has all of
them, and `src/main/faces/guesses.ts` and `web/guesses.js` read by them.

### What cells of level 1 wear on top

In both ways, a piece of level 1 goes on with a picture of 128 x 128 colours, for its own 64 x 64 columns without the ones around
them: west to east, then north to south. Each is the colour of the highest block in one column of blocks. The page shows it on the
highest cell of each column, so that streets and roofs stay sharp from afar.

| Bytes | What |
| --- | --- |
| 2 | the number of colours |
| list | the colours, as those of the cells; 0 where there is nothing |
| 16384 | the place of each spot's colour in that list: the low byte |
| 16384 | the high bytes. Only when there are more than 256 colours |

Pieces from before version 0.1.2 end without it. Up to 0.1.3 those of level 2 had one as well.

## A piece of level 8 to 11

Only such a picture, with one colour for 2 x 2 blocks at level 8, and for twice as many each way with every level. So a whole file
has 256 x 256 colours. One piece of level 3 wears a file of level 8, level 4 one of level 9, and so on. The four pieces of a file
of level 2 share the file of level 8 at the same place, so nothing has to be loaded when the page goes from one to the other.

A colour is halfway between the mean of the four that it stands for and the first of them. The mean alone would blur streets and
trees. In these pictures tops are as dark as what stands beside them makes real blocks, which also tells hills from plains. The
pictures in pieces of level 1 have no shade, and the page shades their cells.

The page loads them after the pieces, which have plain colours until then. Pieces of level 2 wait for theirs, and rougher ones stand
in.

### Biomes

In both ways, a piece of level 0 ends with the colours that its biomes give to grass, leaves and water. When nothing follows,
all of it has those of plains. Colours of levels 1 to 6 are those of the biome already.

| Bytes | What |
| --- | --- |
| number | how many different ones there are |
| 9 for each | grass, leaves and water, with red, green and blue each |
| numbers | which of them each place has, only when there is more than one |

A place is 4 x 4 blocks. There are 18 x 18: the 16 x 16 of the piece and one more on each side, west to east, then north to
south. In between, colours run into each other. Borders run on, so most places can be guessed. The first is 0. Others of the
first row are like the one to their west, and the first of each other row is like the one to its north. The rest are like the
one to their west when those to the north and to the north-west are alike, and otherwise like the one to their north. What
is written is how many places are as guessed, then what the next one is, and so on by turns. The last guesses are left out.

## A piece of level 3 to 6

Five lists of 66 x 66 bytes: the low byte of the height, its high byte, red, green, blue. Height is counted from -64;
0 means there is nothing.

What floats with at least 12 blocks of air below it, such as a plane, is not part of that height. It comes after the five
lists, in nine more with one byte for each spot where something floats: the low and the high byte of its place in the lists
above, of the height where it ends, and of the height where it begins, and then red, green and blue. Most pieces have none.

## A piece of level 7

Two numbers of four bytes: how many props are seen from outside, and how many stand in rooms. Then those props, first
the ones outside. Props that nobody can see are left out. Behind them come the signs with text, if there are any.

| Bytes | What |
| --- | --- |
| 12 | x and z from the corner of the piece, and the height above -64 between them: three floats |
| 36 | how it is turned and sized: nine floats, where its x, y and z point to |
| 4 | the number of its model in `props.gz`, or for the head of a player the number of its skin, with the highest bit set, or for the cloth of a banner the number of its design, with the second highest bit set; for a text display its number, with the third highest bit set. From 3 x 2^29 on, so with both of these bits, it is what a map in a frame shows |
| 4 | how light it is there: a float |

What a map shows has no turn. In place of the nine floats it has: where its east goes, where its up goes (0 to 5 for east, west, up, down, south and north), 1 if it
glows and otherwise 0, 18 bits and then 17 bits of the name of its picture, and four times 0. The first 29 bits of that name are the number of the model less 3 x 2^29.

Signs are only in there while `sign-text` is on. What they say is not in the piece, only where they are:

| Bytes | What |
| --- | --- |
| 8 | how many signs are seen from outside, and how many stand in rooms: two numbers of four bytes |
| 8 | a number below 2^52 that is another one when any of them says something else |
| 1 for each sign | x of its block from the corner of the piece, of all signs. Then z, likewise |
| 1 for each sign | the lower byte of its height above -64. Then the upper byte |
| 1 for each sign | how it stands: 0 to 15 on a post, turned as in the game, 16 to 19 on a wall, looking south, west, north or east. 20 more for hanging signs |
| 1 for each sign | how light it is there, from 0 to 6, plus 8 when its front glows and 16 when its back does |
| up to 3 | nothing, until a multiple of four |

## props.gz

How props look. It is there once a world has any. `props` in `map.json` is its version, or 0.

| Bytes | What |
| --- | --- |
| 16 | the number of models, the number of faces, the width and the height of the picture |
| 12 for each model | its first face, how many it has, and how far it reaches from its middle: a float |
| up to 15 | nothing, until the next 16 bytes begin |
| 64 for each face | its four corners |
| rest | the picture that all models share, with four bytes per dot |

A corner takes 16 bytes: three times two for its place in 1/4096 of a block, three for where the face looks (127 is 1),
three for the red, green and blue that its picture is dyed with, and two times two for its place on the picture.

## heads/

`heads/<number>,<number>.gz` holds the skins of up to 32 heads of players, one after the other. A number stands for the same skin for good,
on every server, so browsers may keep these files. The place of a skin that the server has not got is empty, all bytes 0, and then they must not keep the file.
A piece names each head from the start, and the event `part` with the name `:skins` says which skins have come since: `[":skins",[<number>,...]]`, or `null` in place of
the numbers to pages that have just connected, for which any may have come.

Each skin is 64 dots wide and 16 high, with four bytes per dot: the upper quarter of a skin as the game has it, where the head and its hat are. A prop with
such a number is a box half a block wide around its place, and the hat a slightly larger one. The piece of level 0 has a head of Steve in the same place, which
shows until the skin is here.

## banners/

`banners/<number>,<number>.gz?v=<version>` holds the cloths of up to 32 banners, one after the other. `banners` in `map.json` is the version, and 0
until the plugin has read the pictures of the game. Another resource pack makes another version. When it has no such banner the answer is 404.

Each cloth is 48 dots wide and high, with four bytes per dot, and lies there unfolded. From left to right it has its narrow west (1 dot), its front (20), its narrow east (1) and its
back (20), below one row for its upper and lower end; each is 40 dots high. What lies beside them repeats their last dots, so that nothing else shines in from afar.
A prop with such a number is a box around its place, 20 dots of 1/24 of a block wide, 40 high and one thick. The piece of level 0 has a plain banner of the same colour in the same place.

## maps/

`maps/<name>,<name>.gz` holds what up to 32 maps in frames show. A name is 16 hexadecimal digits and stands for the same picture for good, so browsers may keep these files. When one of the
pictures is not there, or `maps-in-frames` is off, the answer is 404.

First come the 256 colours that a map can have, with four bytes each. Then follow the pictures, one after the other: 128 x 128 bytes, each the number of a colour, from the upper left on.
A picture covers a whole block, and what has no colour lets the frame show through.

## signs/

`signs/<x>_<z>,<batch>.gz?v=<version>` holds pictures of what stands on the signs of a piece of level 7: batch 0 of the first 32 in the piece, batch 1 of the next 32,
and so on. The version is the number that the piece has for its texts plus `signs` in `map.json`, modulo 2^52. `signs` is another number when letters look different, and 0
while `sign-text` is off. For any other version, and for signs that are not in the piece, the answer is 404.

Each picture is 96 dots wide and 96 high, with four bytes per dot: red, green, blue and how dense it is. Its upper half is the front and its lower half the back. There are 96
dots to a block, and on hanging signs 71. The board itself is in the piece of level 0.

## texts/

`texts/<x>_<z>,<number>,<number>.gz?v=<version>` holds pictures of up to 32 text displays of a piece of level 7, one after the other. The numbers are those in the piece without the third highest bit.
`displayTexts` in `map.json` is the version. It is another number when letters look different, and 0 while `display-text` is off. For any other version, and for texts that are not in the piece, the answer is 404.

| Bytes | What |
| --- | --- |
| 12 | how many dots it is wide and high, and how it turns to whoever looks: 0 not at all, 1 around its height, 2 up and down, 3 both. Both sizes are 0 when there is nothing to see |
| 8 | the yaw and the pitch of the display, in degrees: two floats |
| 12 | how far it is moved from its place before it turns, in blocks: three floats |
| 4 for each dot | red, green and blue, already multiplied with how dense it is, and how dense it is |

There are 40 dots to a block before the nine floats in the piece turn and size it. The lowest line stands on its place, and one dot around the edge belongs to the background.

## shapes.json.gz

JSON. Everything is written in columns, which packs to less than half: `solid[7]` belongs to line 7 of `blocks.txt`.

- `quads`: 19 lists, one for each number of a quad. `web/block-shapes.js` says what they are.
- `faces`: how many faces each kind of block has. `solid`, `joins` and `fluid` are 1 or 0 for each kind.
  `fluid` is 1 as well for what stands in water, such as kelp: its last faces are those of the water.
- `faceQuads`: the quad of every face, kind after kind, as the difference to the face before.
- `facePlaces`: how every face lies: its side (0 west, 1 east, 2 down, 3 up, 4 north, 5 south), plus 8 when it lies
  against the next block, 16 when it covers that whole side, 32 when it is clear, 64 when it is
  one of water or lava, and 128 when it is the side of those for where there is more of the same above. The other sides
  are for where there is not.
- `tints`: what blocks are painted with, at most 8. 1, 2 and 3 are grass, leaves and water: each piece has its own, and here
  are those of plains. The others are the same everywhere. Colours that few blocks have are in their pictures. `water`: the number of plain water.

`textures.gz` holds the pictures, 16 x 16 with four bytes per pixel, one after the other.
Parts of larger pictures, such as the sides of signs and chests, share a layer when they are small.

## list.gz

JSON. `version` is the highest version that was ever given out. `files` has four lists for each level, with one number
for each file: x, z, which of its four pieces there are (one bit each), and its version. All but the pieces are written
as the difference to the file before, starting from 0, since that packs far smaller and pages read it faster.

The version goes into the address of the file, so browsers keep every file until it changes. A version never stands for
two contents, so none is used again, and a new map begins at a random one, as browsers may still have files of a map that
was deleted. Older maps have a list without `files`; the plugin reads it and writes a new one.

With more than 100,000 files, so from about 30,000 x 30,000 blocks full of land, pages get a shorter list: without the files of level 0, 1, 2 and 7, and with `parts`, which says
how many blocks wide the squares are that those come in (8192). `list/<x>_<z>.gz` has those of one square, in the same form, with the place of its north-west corner
divided by that width. The page asks for a square once it needs finer pieces than level 3 there. `list.gz` on the disk always has all files.

## Lamps at night

Only the page's layer Night loads these, and only worlds of the kind `land` have them. `light/list.gz` lists the files: four
int32 for each, the level, x, z, and the version, which is the CRC32 of the unpacked file. It is empty until the plugin has
found the first lamps. A place that is not in it is dark.

`light/<level>/<x>_<z>.gz?v=<version>` has 256 x 256 cells, row by row from the north west. A cell is 2, 8 or 32 blocks wide on
level 0, 1 and 2, so a file covers 512, 2048 or 8192 blocks. First come 32768 bytes with four bits for each cell, the lower
half of a byte first: how bright the lamps make the land there, from 0 to 15 as in the game. Then comes one byte for each cell
that is not 0: by how much the height of that light, in steps of two blocks from the bottom of the world, differs from that of the
lit cell before, modulo 256. The first counts from 0.

What lies under roofs, on bridges below others and in rooms is in `light/3/<x>_<z>.gz?v=<version>`, with x and z as on level 0. It holds
boxes of 2 x 2 blocks and 4 of height, but only those that daylight reaches as well, as nobody sees the rest from outside. 8 x 8 x 8 boxes
are a brick, so a chunk has 12 of them on top of each other. First come 1536 bytes with a bit for each brick, the lowest bit of a byte first: those of
the first chunk from bottom to top, and then the next chunk to the east. For each bit that is set come 256 bytes: four bits of light for each box,
from west to east, then north to south, then upwards. The box with the highest block of a place stays dark, or its light would shine onto the roof.

Light comes from what the server saved with each chunk, so a new lamp shows some minutes after it was placed. `light/saved.log` is what
the plugin remembers to find chunks that were saved again. No page gets it. It is a list of notes, one for each region file and with big endian numbers: x, z,
the length of what follows, the CRC32 of those three and what follows, and then, packed with gzip, a number for the way the light was worked out and when each of the
1024 chunks was saved. New notes are added at the end. The last one about a place counts, and one of length 0 says that there is none any more. What
does not fit its checksum was cut off by a kill, as is all after it.

## Changes

`live?world=<name>` tells open pages what happens, as events. For browsers that take gzip, all events of a page are one packed
stream, so each needs only a few bytes for what was in those before it. Beyond 256 open pages, the others get them plain.
These are the events:

- `version`: comes first, with the highest version so far. A page whose list is older loads the list again.
- `change`: `files` are five numbers each: level, x, z, which pieces there are, version. `version` is the highest now,
  and `shapes` the version of the shapes. `tops` holds the exact heights that changed: place, new value, place, new
  value. Places count row by row through the roofs of the whole square, and then through its ground. When many changed,
  `places` comes instead, the names of at most 16 files in `tops/` to load again. When it is more than that, there is
  neither, and the page loads `rough.gz` and its places in `tops/` again.

All of this is about files with plain pieces: a page that has dense or guessed ones makes them plain first, which gives the same bytes
as the plugin once had.

A page that has version 7 of a file and wants version 9 asks for `<file>?v=9&from=7`. When the plugin still remembers
what changed, the answer holds only that, packed with gzip. Otherwise it is the whole file.

| Bytes | What |
| --- | --- |
| 8 | the letters `LM-STEPS` |
| 4 | how many steps follow; each makes one version into the next |

A step is:

| Bytes | What |
| --- | --- |
| 4 | the length of the new version |
| 4 | its CRC-32, as in gzip |
| 4 | the length of what follows |
| rest | by turns new bytes and copies, until the new version is complete |

Each turn is a number and so many new bytes, and then a number of bytes to copy from the old version. Unless that is 0,
one more number says how far to move from the end of the last copy (at first from 0) to the start of this one: twice the
way forwards, or twice the way backwards minus 1. These numbers have seven bits per byte, the lowest first, and the
eighth bit says that more follow.

## Files only the plugin reads

- `blocks.txt`: the kinds of block by number. New ones are added at the end, before any piece uses them.
  A name that was only half written when the server was killed or the power failed gets another that nobody knows, such as `prettymap:lost_812` or `#lost`, so its number stays taken.
- `props.txt`: the looks of props by number, as `blocks.txt` for blocks.
  The name of an item stands first in a line. `#block:` with the name and properties of a block is that block, and `#painting:` a painting: how many blocks it is wide and high, and the name of its picture.
- `heads.bin`, only in `map/` itself: the skins of heads for all worlds. It is a list of notes, as `light/saved.log` is, with the number of the skin instead of x, and 0 instead of z.
  Each note is the length of a name in two bytes, the name of the skin, and its dots, packed.
- `details.log`: which heads and banners with patterns stand in the world, and up to when each region file was searched for them. This is such a list, too. Before there were banners it was `heads.log`.
  Only what the owner wants to see is in there. Each note is a number for what was searched and a time, and then, packed, how many there are (as a
  number below 0), all x, all y and all z, each as the difference from the one before, and what each looks like. Of signs that is only which sides glow, and for the first one in each chunk
  a number made of all their texts there with 16 bytes by chance, which are the note at the lowest x and z that there can be. No text of a sign is in any file of the map. A number above 0 is the older way: x, y, z and look by turns.
  At the end come up to 128 bytes with one bit for each chunk of the region: those that the server told of and that were not read since then from what it saved. The next start reads them again, as a server that was killed may have lost them.
- `props.log`: the files of level 7, as another such list, with x and z of the file. Each takes only some hundred bytes, and as a file of its own a whole block of the disk.
  Up to version 0.1.5 they lay in the folder `7/`. The plugin moves them here at its start.
- `entities.log`: the same as `details.log` for what hangs or stands there without being a block, from the files in `entities/` of the world. What each looks like begins with `painting:`,
  `frame:` or `display:`. Then come the name of its model, as in `props.txt`, and twelve whole numbers: where its middle is from the corner of the block at x, y and z, and where its own east, up and south go,
  all in ten-thousandths of a block. A frame and the item in it are two.
  With `maps-in-frames` a map in a frame has one more, which begins with `map:` and the number of the map in the game.
  A text display begins with `text:#`, a number and the same twelve. The number is made of what the display says and looks like, with 16 bytes by chance as for signs, so no text is in any file of the map.
- `banners.log`, only in `map/` itself: the designs of banners for all worlds, once there is one. This is such a list, too. The note at x = -1 is a number by chance that the version begins with. The one at x = 0
  holds the first 256 designs, packed, and so on, with one line for each: the colour of the cloth, and then each pattern with its own, such as `white red=creeper black=border`. The first design has the number 0.
- `maps.log`, only in `map/` itself: what maps in frames show, for all worlds. This is such a list, too. A note at the number of a map and z = 0 holds the name of its picture and when its file was saved, or
  below 0 when the server told it. A note at any odd z is a picture, packed, and its place is its name. The note at x = -1 and z = 0 is a number by chance that all names are made with, so nobody can find out
  the name of a picture that hangs where nobody sees it.
- `chunks.gz`: how each chunk looked when it was drawn, with its props, and which patches are drawn. For each region file come first the times when
  its chunks were saved and then their fingerprints, as that packs to three quarters of both by turns. The file is many gzip parts in a row: first which patches are drawn, then one part for
  each 2 x 2 region files, and then all the rest. So the plugin can read a few chunks alone. A file with all of that in one part, as the plugin wrote it before, is written anew soon after the start.
  Version 0.1.5 had both numbers of a chunk side by side. The plugin still reads that, but 0.1.5 cannot read files of later versions and draws the map anew.
  At the end stands how blocks looked in all that is drawn: how many kinds were known, a number for how these looked, and `ShapeFiles.STYLE`. When one of them is another
  after a start, that world is drawn anew.
- `area.txt`: the area the map was drawn for (middle x, middle z, radius, and radius north and south or 0), and below it the kind of world, where its roof is cut and how deep caves are shown.
- `loose.txt`: files that were packed in a hurry. They are packed again, dense and as small as they get, while there is
  nothing to draw. Without the line `packing 4` it is from an older version, and all files are packed again. The ninth byte of a file
  says how it was packed: 4 in a hurry, 1 by the plugin's own gzip (`Squeezer`), and 2 by that of Java, as levels 9 to 11 are. Browsers unpack those quicker.
  In a file of level 0 a 3 says that guessing was tried and does not save a block of the disk.
  A file stays as it was when the plugin's own gzip would make it larger, and so does each file in `light/` of up to 4 kB
  or of levels 1 and 2.
- `list.log` and `chunks.log`: what changed since `list.gz` and `chunks.gz` were written. After the server was killed,
  the plugin goes on from there. It draws again what may show blocks that the server has lost. Zeros at the end of `list.log`, as a power cut can leave them, count for nothing.

## Markers

These are not files: the plugin answers from memory. `markers.json?world=<name>` gives all layers of a world, packed
with gzip. Of layers that are hidden at first and have more than 100 markers it only says how many there are.
`markers.json?world=<name>&layer=<id>` gives one layer with all its markers. Pages then follow the event `markers` of `live?world=<name>`:

- `{"to":7}`: there is something new. A page that does not have version 7 loads everything again.
- `{"from":6,"to":7,"goneLayers":[...],"layers":[...]}`: only the difference. A page that does not have version 6 loads
  everything again.

`markers.json` has the second form, with `from` 0. A layer has `id`, `name`, `order`, `shown`, `names` (true when the names of its
icons always show, otherwise left out), `count` (how many markers it
has now, also those that are not in the answer), the ids of markers that
are `gone`, and those to `put` in. A marker has an `id` and one of these:

- `point`: x, y, z
- `line`: x, y, z of every point, one after the other
- `area`: x, z of every corner, for the outline and then for each hole, with `heights`: from and to.
  Without `heights` it lies on the ground
- `circle`: x, z, radius, with `heights`

It may also have `label`, `detail`, `colour` and `fill` (as numbers), `opacity`, `width`, `icon`, `size`, `importance`,
`nearest` and `farthest`. `icons/<name>.png` is the picture of an icon.
