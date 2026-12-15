# Content packs

A pack is a folder in `plugins/Manna/packs/<id>/` with the same layout as the root (`drops/`, `loot/`, ...), a
`pack.yml`, and optional patches. It is a way to ship content, such as a seasonal event, that can be added or removed
as a unit.

```yaml
# packs/winter/pack.yml
id: winter
version: "1.0"
priority: 10
requires:
  RealisticSeasons: "*"
```

The repository has a complete example, [`examples/packs/winter`](https://github.com/MrRoxandi/Manna/tree/main/examples/packs/winter):
copy it to `plugins/Manna/packs/winter` on a server with RealisticSeasons and the `wilds` location, run
`/manna validate`, then `/manna reload`.

## Ids and references

A file in a pack has the id `<pack>:<path>`: `winter:frost`. Quote it in commands: `/manna start "winter:frost"`.
An unprefixed reference inside a pack looks in the pack first, then in the root.

## Patches

A file under `patches/` changes content that already exists:

- `patches/drops/common.yml` modifies the root drop `common`;
- `patches/winter/drops/frost.yml` modifies the drop `frost` of the pack `winter`.

Packs apply by `priority`, lowest first, so a higher number wins. `/manna packs` lists the loaded packs in that order.

## Requirements

`requires` lists plugins (or other packs) that must be present with a matching version. A missing one is
`QL-CFG-040`, and on a reload the previous content stays active.
