# Changelog

## 1.3.1 (2026-12-27)

- Fixed: with Entity Culling installed, the beam of another player's lit Flashlight or headlamp jumped back and forth
  while that player was out of view, behind you for one (GitHub issue 7).
- Beams light Sable vehicles properly: the blocks a beam lands on show in their own colours, about as bright as placed
  blocks do. Before, a dark vehicle stayed dark in the beam, nearly black with True Darkness (asked for on Discord).
- Fixed: a Sable vehicle assembled while one of our beams lit it kept glowing after the light was gone. Vehicles already
  stuck like that clear up on their own.
- Fixed: beams on vehicles resized with Create: Pocket Sized (reported on Discord). On a shrunken vehicle they stopped
  short, on an enlarged one they went through walls, and a beam landing on a shrunken vehicle left it dark. With a
  shader pack, lights on enlarged vehicles were nearly black. Lights reach as far as ever at any size.

## 1.3.0 (2026-12-12)

- Focusing Lens (asked for on Discord): fitted to a Searchlight, Floodlight, Headlight or Rotating Beacon with a
  right-click, it narrows or widens the beam on a Focus box on the lens itself (on a Rotating Beacon, one lens for both
  beams, the box on its base), from 0.4 to 1.6 times the light's own width, and the lens slides out as the beam narrows.
  Narrower beams keep full light further (a Searchlight 25 blocks at its widest, 43 at its narrowest) and spill less
  light round their spot, wider ones light more ground; the item's tooltip lists the reach. With a lens fitted, the side the lens faces shows only the Focus box,
  not Pan and Tilt. Polish a Glass Pane with
  Sand Paper, by hand or in a Deployer, into a Polished Lens, then ring it with four Brass Nuggets. Sneak + Wrench takes
  the lens off before a housing; a broken light drops it. Contraptions, trains and Sable vehicles keep the focus, the
  Clipboard copies it onto lights that have a lens, and Engineer's Goggles show the focus and reach. A Ponder scene
  shows how to fit and focus it.
- With Create: Radars installed, a Pan-Tilt Head follows what a radar sees (asked for on Discord): select a radar
  network's Network Filterer with Radars' Data Link, then click the head, and the light on top turns toward the contact
  the network has selected. It needs rotation like any Create machine: the faster its shaft turns, the faster it follows,
  and without rotation it stays still. With nothing selected it goes back to its sweep and redstone tilt. Engineer's
  Goggles show whether it is following; sneak + Wrench unlinks it. Works on Sable vehicles too.
- Lights can be placed in water and keep it (asked for on Discord): Searchlights, Floodlights, Headlights, Pan-Tilt
  Heads, Rotating Beacons, Warning, Tail and Brake Lights, Edge Lights and Beam Sensors are now waterloggable. Placed
  underwater they no longer leave a dry block round them, which shader packs showed as a clear window through the
  water, and broken they leave the water behind.
- Create's Cardboard Helmet takes a headlamp (asked for on Discord), crafted with a Flashlight as the goggles and diving
  helmets are; it sits on the helmet's brow. Crouching in the full cardboard set, when Create hides the player as a
  box, the lamp moves to the box's front and the beam shines from there.
- The lit square and dye colour now go on every block as it is drawn, not only on full blocks and a list of shapes:
  flowers, grass and crops on their own leaves and petals, leaves on their leaves only, glass on its frame, and
  cobwebs, fence gates, cauldrons, hoppers, anvils, lanterns, pots, our own lamps and blocks from other mods on their
  real shape. Under shader packs and with Create: Atmospherics, which sway leaves and plants, those two stay unpainted
  as before.
- Copycats+ copycats now take the lit square and dye colour of beams and lamps (asked for on Discord), as Create's
  own copycat panels and steps do: blocks, slabs, layers, boards, beams, slices, bytes, half panels, panes, vertical
  steps and stairs, and slopes, vertical slopes and slope layers, painted smoothly along the slant.
- Lights no longer melt snow and ice (asked for on GitHub): the light of Searchlights, Floodlights, Headlights,
  Rotating Beacons and Warning, Tail, Brake and Edge Lights leaves snow layers and ice alone, and snow settles and water
  freezes near them as if they were not there. A brighter torch or lamp of another kind nearby still melts them. Server
  config `lightsMeltSnow` gives back the old behaviour.
- Beams reach further by default: 64 blocks instead of 48 (server config `maxBeamRange`), and a beam cut short by that
  limit now fades out toward it, light, spot and visible beam alike, instead of stopping at full strength.
- Under shader packs that build their own light from light blocks, such as Bliss with floodfill on (asked for on
  GitHub), Searchlights, Floodlights, Headlights and Rotating Beacons now light what they shine on; before, only the
  visible beam showed there. The Flashlight, headlamps and lights and lamps on moving vehicles do the same, also with
  LambDynamicLights or Sodium Dynamic Lights installed, whose light such packs leave out.
- A light standing in another light's beam is now always seen through that beam's haze. Before, some such lights showed
  dark and others hazed, depending on the order the game drew them in.
- Better performance with many lights. The bodies of Searchlights, Floodlights, Headlights (head, yoke, lens, a fitted
  Focusing Lens), Rotating Beacons and Pan-Tilt Heads are now drawn by Flywheel, which ships with Create, as Create
  draws its shafts: kept on the graphics card and redrawn only when they turn or change. Beams are built with half the
  vertices and a much cheaper check for haze near the camera, and beams and lamps wholly out of view are no longer drawn
  each frame. Against 1.2.0, with LambDynamicLights: a hundred lit Floodlights seen from above took 9.9 ms a frame
  instead of 16.3, and standing among them 9.2 instead of 15.1; fifty lit Floodlights 4.6 instead of 7.6; fifty turning
  Rotating Beacons now cost 0.1 ms a frame instead of 2.0, and fifty sweeping Pan-Tilt Heads with a Searchlight each 0.2
  instead of 2.6. With Sodium, the hundred Floodlights took 3.8 ms a frame instead of 8.9 seen from above and 2.6
  instead of 8.7 looking away from them. Placed lights also do their periodic re-trace and surface search on ticks of
  their own rather than all on the same one: 50 Floodlights placed together made one server tick in forty take 36 ms,
  now 2.5 ms at worst. A big block change far from any light (an explosion, a contraption assembling) no longer makes
  every light in the world find its lit faces again at once. Where Flywheel is off (its setting, some shader packs,
  Ponder) the bodies are drawn as before.

### Configs

- Existing configs are kept: values you changed stay as they are, and the new settings below are added with their
  defaults the first time the game starts (NeoForge logs that it is "correcting" the file once; that is this).
- Server config `maxBeamRange`: the default is now 64. A config file that still has the old default, 48, is moved to 64
  once, the first time a world is loaded with this version; any other value is kept.
- New server config `lightsMeltSnow` (off): our light melts snow and ice as it did up to 1.2.0.
- New client config `beamViewDistance` (32 to 512 blocks, default 128, the distance they had before): how far off
  visible beams of placed lights are drawn. Beams on contraptions and trains and of carried lamps keep no limit at 128
  or more, as before; set lower, it limits them too.
- New client config `shaderPacksWithLightBlockLight` (Bliss): shader packs under which carried and moving lights light
  the world with light blocks, as above.

### Licence

- From 1.3.0 Create: Lightworks is under PolyForm Shield 1.0.0, with modpacks, servers, add-ons and compatibility code
  explicitly allowed; 1.2.0 and earlier stay under MIT.

### Known issues

- A Pan-Tilt Head on a contraption, train or piston takes only the world's light, not a dynamic light from
  LambDynamicLights or Sodium Dynamic Lights passing by, as Create's own machines on contraptions do. The light on top
  of it is not affected.

## 1.2.0 (2026-12-04)

- New server config `lightsNeedPower` (off by default), asked for on Discord: placed Searchlights, Floodlights,
  Headlights, Rotating Beacons and Warning, Tail and Brake Lights then need Forge Energy, taken on any side from any
  energy mod's cables (Create Crafts & Additions, Create: New Age, Mekanism and others). Each takes its cost each tick
  while lit (less when dimmed by redstone; `power*` configs, from 2 FE a tick for a lamp to 20 for a Rotating Beacon)
  from a small buffer that covers ten seconds. On too little power a light dims to what its supply pays for and stays
  there, rather than blinking; without any it goes dark. Engineer's Goggles show how full it is or how short, and with
  the config on the lights' items say they need power. Lights on contraptions, trains and Sable vehicles, Edge Lights,
  the Flashlight, headlamps and the Beam Sensor never need power. With the config off, cables do not connect to lights.
- Seen in third person, a player holding a lit Flashlight points it: the arm is raised where they look, the lamp along
  it, and the beam leaves the lens, as Create's Potato Cannon is held (asked for on CurseForge). Unlit, or while the arm
  swings, it hangs as before. First person is unchanged.
- Light housings in Create's metals (asked for on Discord): right-click a Searchlight, Floodlight, Headlight, Rotating
  Beacon, Warning Light or Tail Light with an Andesite Casing, a Copper Casing or an Industrial Iron Block and its base
  and the brass round its lens take that metal's finish, as Create encases a shaft. It costs nothing, and sneak + Wrench
  takes it off again. The housing stays on contraptions, trains and Sable vehicles; Engineer's Goggles name it. Ponder
  shows it in a scene of its own, under each of these lights and under the three casings.
- A headlamp on Engineer's Goggles worn in a Curios head slot now lights, switches with its key and is drawn on the
  head, on the goggles or, with a helmet on, on the helmet's brow (asked for on Discord). When the headgear in the
  helmet slot has a headlamp too, that one is used and the one in the Curios slot is not drawn. Hiding the slot in the
  Curios screen hides the lamp too, not its light.
- Ponder scenes show their beams again under shader packs, and with Create: Sky or Create: Atmospherics loaded: the
  pass that draws the world's beams last had taken the scenes' beams too, and drew them nowhere.
- With Create: Sky, its clouds no longer cover the beams in front of them, and with Create: Atmospherics, its waves no
  longer wash out a beam shining over the sea: the beams are now drawn after both, as under shader packs (client config
  `beamsAfterShaderPack` covers this too). As there, beams also show at full strength through water and glass, and a
  cloud between you and a beam no longer hides it.
- The lit square and dye colour of lights that stand still cost far less: they are kept on the graphics card and drawn
  from there, rather than written out again every frame. Ten Floodlights, two of them dyed, took 8.6 ms of every frame
  on the game's render thread, now 0.25 ms. Moving lights still write theirs every frame, as they move.
- Another player's lit Flashlight or headlamp pointed your way now glows at you, so it no longer looks switched off
  from a few blocks away. Aimed far or into the open, a carried lamp's visible beam thins out into the air before its
  end, rather than running on at full strength and ending there with its top across the sky.
- Beams skimming uneven ground, such as snow layers, no longer show dark wedges along their lower side.
- Standing right beside another player, you now see their Flashlight's or headlamp's beam leave the lamp; it faded out
  within a few blocks of your eyes and only showed from afar.
- Under shader packs, and with Create: Sky or Create: Atmospherics, a beam passing behind a light, or behind a player
  holding a Flashlight, no longer shows through the lamp.
- With Entity Culling and mods built on it, such as Nowheel, a beam no longer disappears when a block hides its lamp:
  lights with beams are on Entity Culling's whitelist.
- Under shader packs, beams no longer show through your first-person hand or what it holds.
- Under Nostalgia, beams no longer show through walls, and under water the places where blocks cut a beam stay on the
  blocks. Nostalgia draws the world at a lower resolution and scales it up; beams now read its TAAU Ratio setting and
  match it. New client config `shaderPacksWithScaledResolution` names such packs (Nostalgia by default).
- An unlit Flashlight held at the side no longer flickers where its tail cap meets the hand of a wide-armed skin.

## 1.1.0 (2026-11-26)

- New: the Flashlight, a brass hand lamp. Right-click switches it on or off, in either hand; it throws a narrow beam
  where you look, and other players see it from your hand. With LambDynamicLights its light keeps up with the view
  every frame. Crafted with a dye, its beam takes the colour; washing it
  with a fan through water, or in a water cauldron, takes the colour off.
- New: the Beam Sensor, asked for on CurseForge and GitHub. It gives a redstone signal while a beam from a Lightworks
  light lands on its lens, stronger the brighter the light there: a Searchlight's, a Floodlight's, a turning beacon's or
  head's, one on a train or Sable vehicle, or a Flashlight or headlamp pointed at it. Dyed, it senses only beams of that
  colour. It powers the block it hangs on, as a lever does.
- New: the headlamp. Craft a Flashlight together with Create's Engineer's Goggles or a Copper or Netherite Diving Helmet
  to fit it; the headgear keeps its enchantments, damage and name, and does all it did before. The lamp sits on the
  forehead and throws a wide, short beam where you look, its dye included. Press H (Controls, under Create:
  Lightworks) to switch it on or off. The headgear alone in a crafting grid gives the Flashlight back. The Flashlight
  has a Ponder scene that shows all of this, goggles and diving helmets say they take a headlamp, headgear with one
  fitted shows a small lens in its dye in the corner of its slot, with JEI the fitting, taking-off and dyeing
  recipes show up like any other, and the Lightworks creative tab holds the goggles and both diving helmets with a lamp
  fitted.
- Warning, Tail and Brake Lights on moving contraptions, trains and Sable vehicles light the blocks round them again:
  the 16 nearest you get a steady dynamic light as strong as a placed lamp's (with LambDynamicLights or Sodium Dynamic
  Lights, or a light block in your own world without one). It does not blink with a pattern, which would rebuild the
  world's lighting up to 10 times a second; the lens still does. Lamps close together share one light. Client config
  `movingLampLight` turns it off.
- Lights on moving vehicles, contraptions and heads light the ground more steadily with LambDynamicLights or Sodium
  Dynamic Lights: their light sits in the middle of the whole beam rather than where its centre lands, so it no longer
  jumps from step to step on terraced ground, and near you a moved light stays where it was for one more tick, so the
  lit patch no longer goes dim for a frame while the game redraws it.
- A Pan-Tilt Head can be aimed: the light's Pan box, hidden on a head until now, turns the head to face that way, where
  it stays, and a sweep swings either way of it. Before, a new head always started facing north (on a Sable vehicle,
  its north before assembly), and the only way to move a sweep's centre was to set the sweep while the shaft turned
  the head past the right spot. A head placed on a floor or ceiling now points its light away from you, as lights do.
- New client config `boardsOnlyWithWrench` (off by default): the Pan, Tilt, sweep and pattern boards show, and take
  clicks, only while you hold a Wrench or a Clipboard, so they no longer cover the light when you just look at it.
- The Floodlight's head no longer sinks into its mounting plate as it tilts, and no longer flickers at the bottom of its
  back when pointing level: behind a rim round its front the housing steps in a pixel, and its yoke sits straight
  on the plate.
- Dyed beams and signal lamps now colour doors, trapdoors, fences, walls, pressure plates, buttons, beds, chests,
  ladders and Create's copycat panels and steps too, not only full blocks, slabs, stairs, carpet, snow, paths and
  farmland.
- Moving lights (on heads, bearings, vehicles and in hand): where a block stands in a beam, its shadow on what the beam
  lights beyond it follows the block's outline, rather than steps two blocks wide.
- The `colouredLight` client config's description no longer says coloured light is off under shader packs: since
  1.0.1 it is drawn after the pack.
- The Rotating Beacon's recipe now starts from its drive: a Shaft at the bottom, Brass Casing above it and the Electron
  Tube on top, with four glass beside them (it took five glass and no Shaft).

## 1.0.1 (2026-11-11)

- The Mods screen's website link now opens the mod's CurseForge page (it opened the GitHub repository); bugs and
  suggestions still go to GitHub Issues.
- A turning Rotating Beacon or Pan-Tilt Head no longer draws its beam a tick ahead of the light it casts: the lit spot
  stays at the beam's end instead of trailing behind it.
- A moving light shining on dirt paths, farmland, slabs, carpet or snow layers lights them evenly. With
  LambDynamicLights some of those blocks inside the beam stayed dark, and with any setup squares of them could be left
  without the lit square. With LambDynamicLights the light round a beam's spot also no longer stops short on the far
  side of where the beam lands.
- The lit square and dye colour of a moving light (on a turning head, a contraption or a vehicle) now follow its beam
  every frame. They were placed 20 times a second while the beam moved on, so on a turning Pan-Tilt Head the spot
  stepped and seemed to flicker. (The light a dynamic lights mod adds still moves a block at a time.)
- Lights on vehicles, contraptions and turning heads now light the world without a dynamic lights mod: each places an
  invisible light block in your own world only, where it lands, and moves it as it moves. It is ordinary block light, so
  shader packs light it too: before, such a light lit nothing but its beam under a shader pack. LambDynamicLights or
  Sodium Dynamic Lights still take over when installed. Client config `clientLightBlocks` turns it off.
- The beam of a light on a contraption or train no longer vanishes when the lamp itself is out of view, say when you
  look down at the ground it lights: it was drawn with the contraption, which the game skips once it is off screen.
- With Fabulous graphics, beams no longer vanish against the ground and walls (they showed only against the sky), and
  the lit square and dye colour no longer draw as black patches.
- Under a shader pack, or with `colouredLight` off, Warning, Tail and Brake Lights no longer work out a coloured glow
  that nothing draws; on moving contraptions that work was redone every block and piled up for the session.
- Under shader packs, visible beams, lens glows and dyed lights' colour are now drawn once the pack has finished the
  picture, so they look as they do without one, in every pack: dyed beams colour what they light again (shader packs
  showed no colour at all), the lit square shows, the pack's sky no longer paints over beams (in the End it hid them), and
  packs that drew beams wrong show them as usual: Bliss (black shapes), Photon (none, and a large white disc round the
  lens), Solas (a faint smear) and Complementary in the End (static). Tested with Complementary Reimagined, BSL, MakeUp
  Ultra Fast, Solas, Bliss and Photon. Client config `beamsAfterShaderPack` turns it off, should beams show through walls
  with another pack; the pack then draws them, and `shaderPacksWithParticleBeams`, `shaderPacksWithBeaconBeams` and
  `shaderPacksWithoutBeams` pick how for packs that draw them wrong.
- Beams shining into water now light it: the invisible light blocks go into water sources too (waterlogged, like
  vanilla's Light block) and give the water back when they go. Before, a lamp aimed into a pond, a flooded cave or the sea
  lit nothing under the surface, standing or on a vehicle.
- With that turned off, a shader pack on and no dynamic lights mod, the first moving light that shines brings a chat tip
  naming the two mods (once a session; client config `shaderHint` turns it off).

## 1.0.0 (2026-11-05)

First release, for Minecraft 1.21.1 with NeoForge 21.1.125+ and Create 6.0.0 to 6.0.x.

### Blocks

- **Searchlight**: a long, narrow beam that lights the block it points at (full to 32 blocks, dark by 48).
  Placed level, facing away from you; hold right-click on its Pan and Tilt boxes to aim it, to the degree.
- **Floodlight**: a wide, short cone (full to 12 blocks, dark by 20) for lighting an area; standing still it
  lights several spots, so it follows notches and uneven walls.
- **Pan-Tilt Head**: kinetic mount under a Searchlight, Floodlight or Headlight. Shaft rotation pans it, an analog
  redstone signal tilts it 6° per level. Its value box makes it sweep back and forth, up to 180° either way of
  where it points when set.
- **Rotating Beacon**: two opposite beams that sweep round with shaft speed; lights where they land once
  stopped.
- **Warning Light**: amber lamp with steady, blink, opposite blink, pulse, double flash and strobe patterns,
  always or only at night (value box); the light it casts follows the pattern.
- **Headlight**: forward beam for vehicles. On a moving contraption, train or Sable vehicle only the
  Headlights facing the way it travels light up, so they swap when it reverses. Powered at assembly, a
  Headlight stays lit both ways.
- **Tail and Brake Light**: red lamp that brightens for a second when its vehicle slows down.
- **Edge Light**: low marker for runways, taxiways and platforms. Dye colours its lens, redstone dims it, you can
  walk and roll over it, and it moves with contraptions and Sable vehicles. Nothing ticks, so it can be placed by
  the hundred; a recipe makes eight.

### Everywhere

- Colour and the lit square land on slabs, stairs, carpet, snow, paths and farmland, and follow blocks as they are placed and broken.
- A beam lights everything inside it: block light goes across the whole lit surface, not only where rays land.
- Create's Clipboard copies settings between lights: aim, dye colour, a Warning Light's pattern, a head's sweep.
- Lights keep landing where they point on Create contraptions, trains and Sable (Create Aeronautics)
  vehicles, measured within 1 block of the drawn beam at 28 blocks a second.
- Redstone dims every light (15 − signal); server config `invertRedstone` makes them light only when
  powered. On contraptions the signal is read at assembly, and Contraption Controls switch lights.
- Dye any light to colour its lens, its beam and the light it casts: a red Searchlight paints a red
  spot, and overlapping colours add up: red and green make yellow. Signal lamps colour the blocks round them too (amber, red), placed or on a moving
  contraption, train or Sable vehicle. Drawn by the mod itself, so it
  works with the vanilla renderer and Sodium; off under Iris shader packs, and switchable with the client
  config `colouredLight`. Block light itself stays white (Minecraft has no coloured block light).
- Looking into a beam, its lens glows softly round it (client config `lensGlow`).
- Standing inside a beam, a faint haze of its light fills the view, stronger towards the lamp (client config `insideHaze`).
- A beam stops on a Sable vehicle in its way instead of shining through it, and its lit square and colour are painted on
  the vehicle and move with it (the vehicle's blocks get no block light).
- Engineer's Goggles show a light's state and brightness.
- Moving lights light the world with LambDynamicLights or Sodium Dynamic Lights, also under shader packs. Without either,
  fixed lights still give light (server light blocks), every beam is drawn, and moving lights paint a brighter spot with a glow round it.
- The visible beam is a square, Minecraft-style truncated pyramid that starts flush on the lens and
  stops where it lands, also where only part of it hits a wall. A beam aimed over open ground still
  lights the ground where its lower edge reaches it. It stays a soft haze when you stand in or
  beside it. Works with Sodium and Iris shaders (fainter with shaders on by default;
  client config `beamVisual` / `beamVisualWithShaders`).
- Recipes, tooltips, a Ponder scene for every block, Sable mass data and our own creative tab.
