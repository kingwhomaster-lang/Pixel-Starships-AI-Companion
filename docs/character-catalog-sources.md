# Character catalog provenance

The app contains an offline snapshot of 519 character records for the character
catalog. The snapshot is derived from a public mirror of Pixel Starships game
data and is cross-referenced with
[Pixel Prestige crew list](https://pixel-prestige.com/crew-list.php).

The app does not request or refresh this catalog at runtime. Names, rarity,
gender, race, final base stats and special-ability fields are stored in
`app/src/main/assets/character-catalog-snapshot.json`. Character records are a
third-party reference and are not claimed to be a complete or officially
guaranteed game database.

The page's working table shape is documented by public clients of the crew
page: rows are `#crewTable tbody tr`, crew collection names come from
`data-crew-collection`, and character links provide the character design ID.
This schema and the 519-record mirror snapshot are used only to build the
offline catalog; the app does not fetch the page at runtime.
