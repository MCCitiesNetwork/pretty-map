// Where the lines of the grid lie: the borders of the maps that players hold in the game.

/** So many blocks wide is what the smallest map in the game shows. */
export const MAP = 128;
/** A map in the game can show twice as much, up to so many times over. */
export const SCALES = 4;
/** The game shifts all its maps, so that the place 0, 0 is in the middle of one. */
const FIRST = -64;
/** The largest maps in the game are so wide, and all the others fit into them. */
const LARGEST = MAP << SCALES;

/** How far it is along one axis to the first line that maps of every size share. It counts from any block, such as the middle of the world. */
export const firstLine = from => ((FIRST - from) % LARGEST + LARGEST) % LARGEST;
