# CurseForge listing (as published, 1.1.0)

## Project settings

- Name: Create: Saw & Chisel Orders
- Summary: Order chiseled blocks and saw cuts (copycats, stairs, slabs) from your Create network. Press + in JEI/EMI or use a Factory Gauge, and the Mechanical Chisel or Saw makes it.

## File

- rechiseledorders-1.1.0-neoforge-1.21.1.jar, display name "Saw & Chisel Orders 1.1.0"
- Release type: Beta, Minecraft 1.21.1, NeoForge, Client + Server
- Same dependencies: Required Create, Rechiseled, Rechiseled: Create. Optional JEI, EMI

### Changelog

- Mechanical Saw orders: order anything the saw makes (Stonecutting and Sawing recipes, like copycat steps and panels) with + in JEI/EMI from the Stock Keeper, or with a Factory Gauge
- The saw only takes packages that carry saw orders, other packages work like before
- + on Create's Block Cutting tab now tells you to use the Stonecutting tab
- Renamed to Create: Saw & Chisel Orders

## Description

# Create: Saw & Chisel Orders

Order chiseled blocks and saw cuts like you order crafting recipes.

Open a Stock Keeper, press **+** on a recipe in JEI or EMI, and send the order to your chisel or saw. The source items get sent to the machine and it makes exactly what you ordered.

This is an addon for Rechiseled: Create, not a replacement. You still need Rechiseled and Rechiseled: Create.

## Quick Features

- **Mechanical Chiseling recipes** in JEI/EMI, one per variant, with a **+** in the Stock Keeper
- **Mechanical Saw orders** for everything the saw makes: use **+** on the Stonecutting or Sawing tab (for example zinc into copycat steps and panels)
- Order different results of the same block at once (for example barky and knitted black wool)
- Turn chiseled blocks back into the original
- Works with a **Repackager** like Mechanical Crafters do: one package per recipe
  - Frogport -> barrel -> Repackager -> belt or chute into the chisel or saw
  - Or a Packager on top of the machine
- Works with **Factory Gauges**: a gauge for a chiseled block or a saw result, with the source as its input, makes the machine craft it
- One order at a time, other packages wait on the belt
- Leftover items come out unchanged
- Works with every Rechiseled variant, including Chipped through Rechiseled Chipped

## Requirements

- Create 6.0.10+, Rechiseled, Rechiseled: Create
- JEI on the client for the **+** (works with EMI too)
- Needed on the server and on clients that want to place orders
