// Where the lines of the two grids lie: the borders of the maps that players hold in the game, and those of chunks.

/** So many blocks wide is what the smallest map in the game shows, and a chunk. */
export const MAP = 128, CHUNK = 16;
/** A map in the game can show twice as much, up to so many times over. */
export const SCALES = 4;
/** The game shifts all its maps, so that the place 0, 0 is in the middle of one. Chunks have a border there as well. */
const FIRST = -64;
/** The largest maps in the game are so wide, and all the others fit into them. */
const LARGEST = MAP << SCALES;

/** How far it is along one axis to the first line that maps of every size and chunks share. It counts from any block, such as the middle of the world. */
export const firstLine = from => ((FIRST - from) % LARGEST + LARGEST) % LARGEST;
