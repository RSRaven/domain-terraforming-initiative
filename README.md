# Domain Terraforming Initiative

![A barren world becomes a jungle world](forum/banner.jpg)

A Starsector 0.98.5a mod. Terraforming is a megaproject: you plan a colony's changes in the DTI Planner, and it builds a Terraforming Control and then structures that run long projects. They change the world's conditions and, in the end, its planet type.

**This is a test version.** All structures and terraforming features are in it, but the unlock quests are not there yet. Please report bugs and ideas in the [issues](https://github.com/RSRaven/domain-terraforming-initiative/issues) or in the [forum thread](https://fractalsoftworks.com/forum/index.php?topic=36308.0).

## What it adds

- **The DTI Planner** in the Intel screen (Terraforming tag, DTI Projects). Pick a colony and make its plan, a list of structures, or let a goal fill it: Lowest hazard, Farm world, Aquaculture world, Terran, or Custom, where you choose the conditions you want. The planner shows which structures fit next, and why the others do not. DTI puts the structures in the build queue one at a time and pays for them from a terraforming fund that you fill. The plan shows its price, the upkeep and the time to the goal. Known planets shows what each surveyed planet can become, with a search and condition filters.
- **The Terraforming Control and 26 terraforming structures.** Each one works on one thing: toxic, dense, thin or no atmosphere; heat and cold; poor light and darkness; tectonic activity; extreme weather; pollution; an inimical biosphere; radiation. Others bring water with comets or take it away, improve the soil, seed marine life, raise the organics through life, or make a mild climate. When the conditions change enough, the planet changes its type. The planner builds them: they are not in the build menu unless you turn on a setting.
- **Reverse projects:** the Atmospheric Siphon, the Deep Core Extractor and the Volatiles Extractor take resources from a world, at a price. The planner builds them too.
- **Colony Development:** Civic Integration, Labor Camps and the Purge Detachment work on the colony's people. Domed Cities (Sky Cities on a gas giant, Seafloor Cities on a water world), the City Agrav Grid and the Impact Defense Grid protect a colony from its hazards. Hydroponic Farms feed a colony that has no farmland.
- **Stations:** click an asteroid in a belt or a field to found a mining station, a colony with no planet. The bigger the belt, the better its ore, and you see it before you pay. An abandoned station can be a colony again, at half the price. You choose its name.
- **Hypershunts:** the Sunbreach Forge, a building on a colony, raises a coronal hypershunt at a blue giant, a blue supergiant or three close stars. It takes years and many goods. Without AoTD it works at once, by the base game's rules; with AoTD you claim the frame and restore it with AoTD's projects. The sector map shows how far every working hypershunt you know reaches.
- **A new planet:** the Demiurge, a very expensive ship, turns an asteroid belt or field into a bare rock world. You see its ore before you confirm. The ship and the belt are used up.
- **The Orbital Habitat:** a building that puts stations around a planet for good. A colony of size 6 can then grow to size 7.
- **24 special items** that make projects faster or cheaper. They wear out. DTI can take them, and AI cores, from the colony's storage.
- **Projects take goods.** A short supply stops a project, and a long one makes it lose progress.
- **DTI Projects** also lists every running project and build, by colony.
- **Planet history:** each planet with a Terraforming Control gets an entry in the same tab, with DTI's events and their dates. When a world changes its type, the entry shows the old and the new planet side by side. It stays when you lose the colony, and you can delete it.
- **Ecology events:** sometimes a long project gets an event with a choice, good or bad, and now and then a disaster. Crews that finished 3 projects of a structure know the work: fewer disasters, more good news, lower costs.
- **Terraforming contracts:** your colonies are not the only worlds that need terraforming, and some people will pay for the work. Finding them is up to you.
- **The terraforming black market:** a few brokers in the sector sell, buy and swap DTI items for credits. The better your standing with them, the more they have to sell. Finding them is up to you.
- **The Captive Sun** lights a dark world with a small star of its own.
- **Settings** in LunaLib: switch terraforming or Colony Development off, turn single kinds of projects off, show the terraforming structures in the build menu, take items and cores from storage, turn the brokers, the mining stations, the old stations, the hypershunt, making a planet or the Orbital Habitat off (for example to use those of TaSC), and change the numbers.

## Pictures

![The same planet: Barren, Barren-Desert, Jungle](forum/s4-before-after.jpg)

Every structure with its picture and its game text, by group: [the Terraforming Control](forum/structures-01-terraforming-control.png), [atmosphere](forum/structures-02-atmosphere.png), [temperature](forum/structures-03-temperature.png), [light](forum/structures-04-light.png), [tectonics, weather, pollution, biosphere, radiation](forum/structures-05-tectonics.png), [water](forum/structures-06-water.png), [soil](forum/structures-07-soil-and-farmland.png), [marine life](forum/structures-08-marine-life.png), [climate](forum/structures-09-climate.png), [reverse projects](forum/structures-10-reverse-projects.png), [Colony Development](forum/structures-11-colony-development.png). And [the 24 items](forum/items.png).

## Requirements

- Starsector 0.98.5a
- [LunaLib](https://fractalsoftworks.com/forum/index.php?topic=25658.0)

Optional:
- **Ashes of the Domain (Vaults of Knowledge):** the structures come with research, on their own tab with 39 techs in 6 eras, like AoTD's; 8 of them give small bonuses to the projects. The DTI Planner opens with the Eridani-Utopia Charter. The AoTD workshop can make our items.
- **MagicLib:** five achievements, three of them hidden.
- **Console Commands:** test commands `DTI_Unlock`, `DTI_Status`, `DTI_Progress`, `DTI_Short`, `DTI_Sun`, `DTI_Event`, `DTI_Contract`, `DTI_BlackMarket` and `DTI_Belts`.

Tested with Nexerelin, AoTD, DIY Planets and TaSC.

## How to unlock the structures

The unlock quests are not in the mod yet.
- **With AoTD:** research the techs on the DTI tab. The Eridani-Utopia Charter unlocks the Terraforming Control and the DTI Planner.
- **Without AoTD:** every structure is unlocked from the start. The LunaLib setting **Unlock without quests** (DTI, General tab) does this, and it is on by default until the quests are in the mod.

## How to start terraforming

Open the Intel screen, the Terraforming tag, DTI Projects, then Your colonies. Click a colony, pick a goal or add the steps yourself, put money in the terraforming fund, and press Start plan. DTI builds the Terraforming Control first if the colony has none. The LunaLib setting **Terraforming in the build menu** (DTI, Terraforming tab) puts the structures in the build menu too, as before 0.5.0.

## Install

1. Unzip the folder into `Starsector/mods`.
2. Enable "Domain Terraforming Initiative" in the launcher (or in TriOS).

You can add DTI to a running game. It misses only the marine life that a new sector places on some water worlds; a Reef Seeder can still bring marine life to a water world.

You cannot remove DTI from a save. Once you save a game with DTI on, that save needs DTI to load, even if you never built or researched anything from it. Keep a copy of your save from before you add DTI.

## What comes next

The plan by version, with no dates. It can change, mostly from what you report.

- **0.7:** the quests: the unlock paths and some hidden content.
- **0.8:** AI factions terraform their own worlds.
- **0.9:** AI raids on your research, and a smarter AI.
- **1.0:** the full release, after the last tests and bug fixes.

## Credits

Thanks to Alex and the Fractal Softworks team for building Starsector, a great game with the room for mods like this one.

Inspired by **DIY Planets** (kentington, now the community edition) and **Terraforming & Station Construction** (boggled). This mod takes ideas only: it has no code, text or art from them. The art was made for this mod; the pictures of the Stellar Shade and the Stellar Mirror in `forum/` are the base game's.

## AI use

- Art (building pictures, item icons, tech icons, and condition icons): Gemini Flash in the Gemini web app, Gemini 3.5 Flash.
- Texts: Claude Opus 5.5 and 5.6, as a text helper that helped proofread and fix issues in the texts.
- Code: Claude Opus 5.5 and 5.6, as a code helper that helped write most of the code and configs.

No extra training data was used.

## For modders

The Java source is in `src/`. To build `jars/dti.jar`, compile it for Java 8 with the game's jars, LunaLib, AoTD Vaults of Knowledge, Console Commands and MagicLib on the classpath.

## License

MIT, see [LICENSE](LICENSE).
