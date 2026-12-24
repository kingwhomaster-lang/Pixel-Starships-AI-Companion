# Room catalog and ship layout data

The bundled room snapshot comes from a user-provided Pixel Starships database
archive. It is included to make basic browsing and layout planning available
offline. Its records and parameters may be incomplete, unverified, or out of
date; missing room dimensions are shown with a one-cell planning footprint
instead of being inferred.

When online, the app can refresh room data from the
[PixyShip rooms API](https://pixyship.com/api/rooms) and ship data from its
ships API, caching responses in private app storage. Hull masks and dimensions
are enforced only when those records provide them. Without a verified mask,
the editor uses a free rectangular grid.

When a PixyShip room record includes sprite atlas coordinates, the layout editor
loads the corresponding official Pixel Starships atlas over HTTPS, crops that
sprite, and scales it to the room's recorded grid width and height. Atlases are
cached in private app storage. Opening the editor refreshes the room catalog if
the available records do not include sprite metadata, then applies matching
sprites to rooms already placed in a saved layout. Rooms without sprite
metadata keep the editor's original vector fallback.

The editor is an independent implementation of a grid-based layout workflow.
It does not include Pixel Prestige's source code or graphics, and its saved
layouts remain local to the app profile; it does not import from or export to
the game.
