> [!WARNING] 
> This mod has been created with the help of AI. I have tested in game to make sure it functions as I wanted it to. I always recommend verifying the source code before implementing it into modpacks.

# Create: Saw & Chisel Orders

Addon for **Create** and **Rechiseled: Create** (NeoForge 1.21.1, Create 6.0.10). Order chiseled blocks and
saw results (copycat steps and panels, stairs, slabs, shafts...) from your Create logistics network the same
way you order crafting recipes for Mechanical Crafters. Works with the Stock Keeper's "+" in JEI/EMI and with
Factory Gauges.

(Formerly "Chisel Orders for Rechiseled: Create". The mod id is still `rechiseledorders`.)

## How to use

1. Build a Mechanical Chisel (blade facing up, powered) and get the ordered packages into it, like you
   would for Mechanical Crafters. Either:
   - **Repackager line (recommended):** frogport -> barrel -> Repackager (with a redstone signal, like any
     packager) -> belt/funnel/chute into the chisel. The Repackager merges an order that arrived in several
     boxes and, like for crafters, makes one package per recipe (all the wool for barky in one package, all
     the wool for knitted in another). The chisel opens each package and works through it one block at a time, or
   - **Packager on top:** place a Packager on the chisel by clicking its top face (like on a chest), with its
     frogport above.
   Give the frogport an address, for example `chisel`.
2. Route the chisel's output wherever you like (belt, funnel, depot, your own frogport back to storage). The
   chisel outputs exactly like it always does.
3. Open a Stock Keeper. With it open, look up the chiseled block you want in JEI or EMI (press R on it, for
   example a chipped black wool). On the **Mechanical Chiseling** tab (one recipe per variant) press **+** (shift + click for a
   full stack), and repeat for every variant you need. Several variants of the same source block are fine.
4. Set the amounts in the Stock Keeper as usual, type the chisel's address, and press Send.

The network sends the source blocks (for example plain black wool) to the chisel, and the chisel makes
exactly the variants and amounts you ordered.

## Mechanical Saw

The Mechanical Saw (blade facing up) works the same way, for everything the saw can make: Create's Sawing
recipes and Stonecutting recipes (when Create's `allowStonecuttingOnSaw` setting is on, the default).

- In the Stock Keeper, press "+" on the **Stonecutting** or **Sawing** tab (one recipe per result), for
  example zinc ingot -> 4 copycat steps. Several results from the same input are fine: zinc for steps and
  zinc for panels in one order.
- Create's **Block Cutting** tab shows every cut of an input as one recipe, so its "+" can't know which one
  you want; it shows a message pointing to the Stonecutting tab.
- Feed the saw with a Packager on top or a Repackager line, like the chisel. The saw cuts each item with the
  recipe you ordered instead of cycling through its recipes.
- Factory Gauges: set the gauge to the result (copycat step), connect the input's gauge (zinc ingot) as its
  only input, and set the recipe address to the saw.
- The saw only takes over packages that carry saw jobs. Every other package keeps Create's behaviour (the saw
  opens it and the contents pass through), so existing saw unpacking setups are unchanged.

## Factory Gauges

A Factory Gauge works too. Set the gauge to the chiseled block (for example barky black wool), connect the
original block's gauge as its only input, and set the recipe address to your chisel. When the gauge requests
more, the chisel makes exactly the gauge's block from the input. Gauges with a crafting arrangement or several
inputs are left alone, so Mechanical Crafter setups work as before.

## Details

- Use the **Mechanical Chiseling** tab, not Rechiseled's own "Chiseling" tab. That tab shows every variant of
  a group as one recipe, so its "+" can't know which one you want; it shows a message pointing here.
- Recipes on the Mechanical Chiseling tab:
  - original -> each variant (black wool -> barky black wool). The input is only the original, so an
    order never uses up chiseled blocks you have in storage.
  - any variant -> original: one recipe (black wool from "any chiseled black wool", the input cycles like on
    Rechiseled's page). "+" takes whichever variants are in storage.
  - Variant -> other variant is two orders: back to the original first. Every variant Rechiseled knows works, including the Chipped
  variants added by Rechiseled Chipped.
- The Mechanical Chisel always makes one block from one block.
- Orders from several packagers can arrive out of order. The chisel holds the ordered items until the box
  that carries the job list arrives (`orderGraceTicks`, default 30 s). After that, unclaimed items are
  chiseled normally.
- Items of a chisel order that no job needs (extra items, or an invalid job) leave the chisel unchanged.
- Packages without order data (sign-addressed packagers, manual) work exactly as before.
- Breaking the chisel drops any items waiting in it. Jobs and waiting items are saved with the world.
- Config: `config/rechiseledorders-common.toml` (`orderGraceTicks`, `bufferCapacity`).
- One order at a time: while the chisel is working on an order it refuses new packages, which wait where
  they are (belt, chute, funnel, or the packager/frogport). Only more boxes of the same order are let in.
- A Repackager is optional: the chisel also collects an order's boxes itself when they arrive separately.
- Any package put into the chisel is opened. Packages without an order (for example from a sign-addressed
  packager) are chiseled normally, like loose items.

## Install

The mod is needed on the **server** (the chisels run the jobs there) and on the **client** of anyone who
wants the "+" in JEI/EMI. Players without it can still join; they just cannot place chisel orders.
Requires Create 6.0.10+, Rechiseled 1.2+, Rechiseled: Create 1.1.1 (the saw part needs only Create, but the
mod currently requires Rechiseled: Create to load). JEI or EMI (with JEI) on the client.

## Building and testing

```
./gradlew build            # jar -> rechiseledorders-<version>-neoforge-1.21.1.jar (also runs unit tests)
./gradlew test             # unit tests for the job logic
./gradlew runTestClient    # visible automated in-game test, sound muted
./gradlew runTestClient -Prechiseledorders.keepOpen=true   # same, but stay in the world afterwards
./gradlew runServer        # dedicated server with the mod (run-server/), to check it boots
```

`runTestClient` opens a flat creative world and builds a row of labelled test setups in front of you. Each
one is a creative motor, a Mechanical Chisel (or, in the second row, a Mechanical Saw) and a Packager, fed
real Create packages. It then builds a
Stock Keeper network and presses "+" through JEI and through EMI. It also opens the Mechanical Chiseling page in EMI from the Stock Keeper and clicks the real "+" button.
The results appear in chat and in
`run-test/rechiseledorders-test-report.txt`, with screenshots in `run-test/screenshots/`.

The build compiles against the exact mod jars listed in `gradle.properties` (Create, Rechiseled, Rechiseled: Create,
JEI, EMI and their libraries). Put them in `libs/mods`, or set `pack_mods_dir` in your `~/.gradle/gradle.properties`
to a mods folder that has them. They are only read, never bundled into this mod.
