# Changelog

## 0.6.3

- **Orbital Habitat:** a new Colony Development building. It costs 1,500,000 credits and takes 360 days. It puts stations around the planet for good: the colony can grow to size 7, its population grows faster (+5), and its Orbital Works make 1 more of each good.
- **Where:** on a planet with a colony of size 6, once for each planet. When another mod has the size limit at 7 or more, it is not offered.
- **With AoTD:** one new tech, Orbital Habitation. It needs Orbital Construction. The upgrades of Orbital Works get the +1 too. It does not work together with the Cryorevival Facility of AoTD.
- **Domes:** Domed, Sky and Seafloor Cities can now be built only on a colony of size 3 to 5, and they always take 1 from the size limit. Domes that stand stay.
- **Making a planet:** a shorter page, with the ore of the new planet and what it means for a mining station there.
- **Captive Sun, mirrors and shades:** a new one now takes a free place in orbit and does not cover another one. Old ones stay where they are.
- Two new LunaLib settings: **Orbital Habitat** (Colony Development tab, on by default), and **Making a planet: standing loss** (Terraforming tab, -200 by default, 0 for no loss).
- Works with saves from 0.6.0.

## 0.6.2

- **Making a planet:** the Demiurge, a civilian capital ship, turns an asteroid belt or field into a new planet. Click an asteroid with the ship in your fleet, look at the ore, choose a name, and the planet is there at once. The ship and the belt are used up.
- **The planet** is a bare rock world with no atmosphere, or a small moon when the belt is around a planet. Heat, cold and light follow its place in the system. It has the ore that a mining station would get there, and it is yours to settle and terraform.
- **Without AoTD** the ship comes from custom production, for 1,500,000 credits. **With AoTD** it is a Black Site project, 3,000,000 credits and 150 days in three stages, and it opens with Planetary Synthesis.
- **A mining station in the belt** loses its ore for good. The page warns you before you confirm. When the station belongs to another faction, that is an act of war.
- Two new LunaLib settings (Terraforming tab): **Making a planet** (on by default) and **Making a planet: the ore** (from the belt, or random).
- One new achievement with MagicLib.
- Fix: when DTI took a deposit or farmland away, its supply stayed until the next load. Now it stops at once.
- Works with saves from 0.6.0.

## 0.6.1

- **Build a hypershunt:** the Sunbreach Forge, a new Colony Development building, raises a coronal hypershunt at the star of its system. It costs 750,000 credits and takes 150 days to build. Then its project runs for 600 days and needs 5 metals, 4 heavy machinery and 4 transplutonics each month. With AoTD it also needs 2 Domain-grade machinery, 2 refined metal and 1 enriched transplutonics.
- **Where:** at a blue giant, a blue supergiant, or three stars close together. One hypershunt for each system. Any colony in the system can hold the Forge, a mining station too.
- A building site stands at the star from the first day. Its tooltip shows the progress.
- **Without AoTD** the hypershunt works at once: colonies within 10 light-years use it with a Hypershunt Tap. It has no guards, and there is nothing to repair.
- **With AoTD** the Forge builds the frame. Claim it at the star, then restore it with AoTD's own projects. One new tech, Hypershunt Construction. It needs Orbital Construction and AoTD's Megastructure Analysis, and no terraforming tech.
- **On the sector map:** a circle shows how far each working hypershunt reaches that you know, whoever built it. With AoTD a small ring marks the systems with a working receiver. The **Hypershunts** button next to "Fuel range" hides and shows them.
- Two new LunaLib settings (Colony Development tab, on by default): **Hypershunt** and **Hypershunt ranges on the map**. The first one off stops new Forges only.
- With both station settings off, Orbital Construction can still be researched while Hypershunt is on.
- For modders: `data/config/dti/hypershunt_stars.csv` lists the star types.
- Works with saves from 0.6.0.

## 0.6.0

- **Mining stations:** click an asteroid in a belt or a field to found one. It is a colony of size 3 with no planet and 100% hazard, with a Spaceport and Mining in its build queue. It costs 750,000 credits, 1,000 crew, 1,000 metals, 300 heavy machinery and 250 transplutonics.
- **The ore follows the belt:** a small belt has moderate ore and sparse transplutonic ore, one with 150 rocks or more has abundant ore of both. You see it before you pay. The station takes the place of the asteroid. One mining station for each belt or field, whoever built it; a lost one frees its belt.
- **Old stations:** an abandoned station, for example a colony that was lost, can be a colony again for half that price. Its cargo and ships stay in its storage, and a station that mined before gets its deposits back.
- You choose the name of a station, new or old, as for a colony on a planet. You pay when you confirm it.
- There is no terraforming on a station. Hydroponic Farms work there. The domes, the City Agrav Grid and the Impact Defense Grid need a planet.
- **With AoTD:** one new tech, Orbital Construction, for both. It needs Hydroponic Agriculture and AoTD's Advanced Mining Equipment, and no terraforming tech.
- **With TaSC:** both mods can bring an abandoned station back. Use the one you like, or turn DTI's off.
- With Nexerelin and DIY Planets, the asteroid menu has the options of all mods and only one "Leave".
- Two new LunaLib settings (Colony Development tab, on by default): **Mining stations** and **Old stations**. Off stops new ones only; your stations stay. With both off, the AoTD tech cannot be researched.
- DTI has its own icon in the LunaLib settings list.
- A console command: `dti_belts` lists the belts where your fleet is, with their ore.
- Works with saves from 0.5.6.

## 0.5.6

- **A new look for the DTI Planner:** the terraforming fund is on top of all three pages, and the help texts are now tooltips.
- **Your colonies** shows the colonies, the open plan and what you can add side by side. The plan shows the planet now and after, the step that runs, and its price, upkeep and time. A colony with no plan shows each goal with its hazard, steps, price and time.
- **What fits:** the list on the right shows the structures that fit after the last step and what each one does there. The others say why they do not fit. The list changes after every change of the plan.
- **Undo** takes back your last change, until you press Start plan or Change plan.
- **Conditions:** click the farmland, marine life or organics you want, or a condition to remove or add. A second click takes it back. What the plan changes is gold.
- **Projects:** one box for each colony. Click it to open the colony's plan.
- **Known planets:** the filters on top, the list on the left, the steps of the open planet on the right.
- A plan now ends at once when its last structure is done.
- Fix: no plan was found for Volturnian Lobster Pens as a condition.
- Fix: a second copy of a structure that is not possible at its place now shows in red, and the plan cannot start with it.
- Works with saves from 0.5.5. Your plans and your fund stay.

## 0.5.5

- **The terraforming black market:** a few brokers in the sector trade DTI items for credits, off the market lists. They sell items, buy yours, and swap one item for another of the same tier for a fee. Your terraforming work and the items you sell them raise your standing with all of them, and a higher standing means more stock. Finding them is up to you.
- An item you get from a broker says so in its tooltip. It works like any other, but it gives no standing when you sell it back.
- A new LunaLib setting, **Terraforming brokers** (Terraforming tab, on by default), turns the access to the brokers off.
- You can add 0.5.5 to a save from before it: your standing starts at 0.
- A console command for tests: `dti_blackmarket`.

## 0.5.0

- **The DTI Planner** is now how you terraform. DTI Projects, in the Terraforming tab of the Intel screen, has three pages: Projects, Your colonies and Known planets. The planner pages show once the Terraforming Control is unlocked (with AoTD: the Eridani-Utopia Charter researched) and terraforming is on.
- **Not in the build menu:** the terraforming structures and the reverse projects (Atmospheric Siphon, Deep Core Extractor, Volatiles Extractor) are no longer in the build menu by default. The planner puts them in the build queue. The LunaLib setting **Terraforming in the build menu** (Terraforming tab, off by default) shows them there again. The Terraforming Control and Colony Development stay in the menu.
- **Plans:** on Your colonies, a colony's plan is a list of structures. Add a step from the pictures, remove one, or drag it to another place. DTI puts one structure at a time in the build queue, the Terraforming Control first if the colony has none. A step that cannot start yet waits and says why. A plan can pause, resume and be cancelled; a change to a started plan waits for Change plan.
- **Goals** fill a plan for you: Lowest hazard, Farm world, Aquaculture world, Terran (when the colony can reach it), and Custom, where you choose the farmland, marine life and organics you want and the conditions to remove or add. DTI looks up to 12 steps ahead and uses only the structures you have unlocked.
- **Price, upkeep and time:** a plan shows its full price and what is still to pay, the upkeep now, while it runs and after, the hazard after, and the time to the goal in months or years.
- **The terraforming fund:** plans pay only from it. Add money to it or take it back at any time. Drag the plans into an order: the top plan pays first. Pay up to here moves money from the fund to one plan; a plan you have not started yet is then kept.
- **Structures that run:** a colony with terraforming structures or reverse projects being built, queued or at work and no plan gets a Custom plan of them, also in a save from 0.4.5. Pause plan pauses their projects. Cancel plan, and Remove on a step whose project runs, shut them down as the colony screen does, after a question.
- **Known planets:** every fully surveyed planet that nobody owns, in a list with a search, condition filters (must have or must not have), a goal with the steps to reach it, and sorts by distance, hazard and steps. Show on map finds a planet on the map.
- **Organics from life:** the Kerogen Culture (land with an atmosphere, Soil Engineering) and the Plankton Bloom (water worlds, Marine Ecology) raise a planet's organics one level a step, up to the best level its planet type has in the base game. They are expensive. Biosphere Seed Vaults fit them, and a LunaLib setting turns them off.
- **Items and cores from storage:** with **Items from storage** (General tab, on by default), a DTI project that starts takes the best fitting DTI item from the colony's storage. With **AI cores from storage** (off by default), the Terraforming Control and the DTI project buildings take the best AI core from the colony's storage each day. DTI never replaces a core or an item you put in. A core or an item in a building draws the Luddic Path, and a core counts for Hegemony AI inspections.
- **Research (with AoTD):** the DTI tab has 6 eras like AoTD's and fits on one screen, and every tech after the first has a line from a DTI tech it needs. The 28 old techs cost less: 1,570 days and 329 databanks in all, from 1,910 and 530. Some need a different DTI tech first: Magnetosphere Engineering needs Atmospheric Accretion, Atmospheric Remediation needs Weather Control, Cometary Hydrology needs Hydrosphere Extraction, Deep Core Extraction needs Crustal Engineering, Soil Engineering and Marine Ecology need Ecological Reclamation, and Gravitic Fields needs Impact Interdiction. A tech you have researched stays researched.
- **8 new techs** (with AoTD), each with a small bonus: fewer project days, cheaper buildings, fewer goods, faster AI cores, less unrest, more time before a shortage sets a project back, and slower going back. **Unlock without AoTD research** and `DTI_Unlock` give the bonuses too. The tooltip of each setting a bonus changes says that a DTI research bonus can improve it.
- The 10% upkeep cut of Atmospheric Forging, Stellar Arrays, Artificial Suns, Deep Crust Anchoring, Gaian Soils and Ocean Gardening now also counts with **Unlock without AoTD research** or `DTI_Unlock`.
- The Projects page also lists the DTI structures being built.
- The Stellar Mirror Array has a new picture.
- Fix: a paused, stopped or going-back project no longer finishes at once when a lower **Project time multiplier** puts its progress past its new total; it finishes on its next day of work.
- For Starsector 0.98.5a.

## 0.4.5

- **Before and after:** when DTI changes a planet's type, its entry in the planet history shows the old and the new planet side by side.
- **Planet history** is easier to read: the date, a title, then one line for each change.
- **Achievements** (with MagicLib; DTI still runs without it): World Shaper, Second Terra, and two hidden ones.
- **Ecology events:** sometimes a long project gets an event with a choice, in the Terraforming tab of the Intel screen: 16 events, good, bad and disasters. After you finish 3 projects of a structure, its crews know the work: disasters are rarer, good news more common, and the costs lower. With no answer in 30 days, the last choice applies. A LunaLib setting turns them off.
- **Terraforming contracts:** your colonies are not the only worlds that need terraforming, and some people will pay for the work. Finding them is up to you.
- Console commands for tests: `dti_event` and `dti_contract`.

## 0.4.3

- **Comet Shepherd on Barren-Desert:** a Barren-Desert with no hard condition (very cold, very hot, no, thin or toxic atmosphere, irradiated, darkness) was stuck: no structure could change its type. The Comet Shepherd now works there and makes it Arid.

## 0.4.2

- **A calm Captive Sun:** a small yellow star in orbit, in place of the pulsing lamp. It still lights the planet's night side. A Captive Sun you built before turns into the star when you load the game.
- **Planet history:** in the Terraforming tab of the Intel screen, each planet with a Terraforming Control gets an entry with DTI's events and their dates. It stays when you lose the colony, and you can delete it. A save from before 0.4.2 gets an entry for each colony that has a Control.
- A console command for tests: `dti_sun`.

## 0.4.1

- **Unlock without quests** is on by default: without AoTD, every structure is unlocked from the start. With AoTD, the research still unlocks them. The setting goes back to off when the quests are in the mod. A game that already saved this setting in LunaLib keeps its value.

## 0.4.0

The first public test version.

- The Terraforming Control and 24 terraforming structures for atmosphere, temperature, light, tectonics, weather, pollution, biosphere, radiation, water, soil, marine life and climate, with planet type changes.
- The reverse projects: Atmospheric Siphon, Deep Core Extractor, Volatiles Extractor.
- Colony Development: Civic Integration, Labor Camps, Purge Detachment, Domed Cities, the City Agrav Grid, the Impact Defense Grid, Hydroponic Farms.
- 24 special items.
- DTI Projects in the Intel screen.
- With AoTD: 28 techs on their own research tab.
- LunaLib settings.
