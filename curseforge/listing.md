# CurseForge listing (as published)

## Project settings

- Name: Chisel Orders for Rechiseled: Create
- Summary: Order chiseled blocks from your Create network. Pick the variant in JEI/EMI, send it, and the Mechanical Chisel makes it.
- Class: Mod; Category: Create
- License: MIT

## File

- rechiseledorders-1.0.0-neoforge-1.21.1.jar, display name "Chisel Orders 1.0.0"
- Release type: Beta
- Minecraft 1.21.1, NeoForge, Client + Server
- Required: Create, Rechiseled, Rechiseled: Create. Optional: JEI, EMI
- Changelog: First release.

## Description

# Chisel Orders for Rechiseled: Create

Order chiseled blocks like you order crafting recipes.

Open a Stock Keeper, press **+** on a Mechanical Chiseling recipe in JEI or EMI, and send the order to your chisel. The source blocks get sent to the Mechanical Chisel and it makes exactly what you ordered.

This is an addon for Rechiseled: Create, not a replacement. You still need Rechiseled and Rechiseled: Create.

## Quick Features

- **Mechanical Chiseling recipes** in JEI/EMI, one per variant, with a **+** in the Stock Keeper
- Order different variants of the same block at once (for example barky and knitted black wool)
- Turn chiseled blocks back into the original
- Works with a **Repackager** like Mechanical Crafters do: one package per recipe
  - Frogport -> barrel -> Repackager -> belt or chute into the chisel
  - Or a Packager on top of the chisel
- Works with **Factory Gauges**: a gauge for a chiseled block with the original as its input makes the chisel craft it
- The chisel does one order at a time, other packages wait on the belt
- Leftover items come out unchanged
- Works with every Rechiseled variant, including Chipped through Rechiseled Chipped

## Requirements

- Create 6.0.10+, Rechiseled, Rechiseled: Create
- JEI on the client for the **+** (works with EMI too)
- Needed on the server and on clients that want to place orders
