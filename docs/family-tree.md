# The family tree on the TV

The screen draws everyone at once: a row per generation, oldest at the top,
couples side by side, children under their parents. The remote walks from
person to person. Select zooms into whoever you are on, with their parents,
brothers, sisters and children lit up and the rest faded back, and opens
their card. Back zooms out to the whole tree again.

The order within each row is worked out in `Layout.kt`, not written down
anywhere: rows are sorted by the average position of the family above and
below until the lines stop crossing, then each couple is nudged towards its
own children as far as its neighbours allow. Add a person and the tree
rearranges itself around them.

# Adding someone to the family tree

The tree the TVs show is one file: `app/src/main/assets/family.json`.
Edit it, commit it to `main`, and every TV picks it up the next time the
Family Tree screen is opened. No new version of the app, nothing to install.

How it works: the app ships with a copy of that file, so the tree is there
the moment you open the screen even with no internet. It then fetches
`family.json` from `main` and, if that one is newer, swaps to it and keeps
it for next time. A download that is broken or is not a tree is thrown
away, so nothing on the internet can empty the screen.

## One person

```json
{
 "id": "lora-r",
 "name": "Lora Rozenfeld",
 "branch": "ROZENFELD",
 "living": true,
 "father": "someone-id",
 "mother": "someone-id",
 "spouses": ["someone-id"],
 "siblingsNamed": ["ilya-r"],
 "relatives": ["anthony-v"],
 "years": "1936 - 2015",
 "place": "Odessa",
 "facts": ["One short line.", "Another."],
 "photo": "eric",
 "photoUrl": "https://example.com/picture.jpg"
}
```

Only `id`, `name` and `branch` are needed. The rest can be left out.

- `id` is yours to choose, lowercase with hyphens, and must be unique.
- `branch` is one of GENDLER, MORDKOVICH, KRIVOSHEYEV, VINOGRADOV,
  ROZENFELD, ALEKSEYEV. It only sets the colour.
- `father` and `mother` are ids. Children, brothers and sisters work
  themselves out from those, so you never list them.
- `siblingsNamed` is for a brother or sister whose shared parents we cannot
  name, and `relatives` for someone certainly in the family whose exact link
  is still open. Both have to be written on both people.
- `spouses` has to be written on both people too.
- `photo` names a picture that ships in the app (`fam_eric.webp` is
  `"eric"`). `photoUrl` is for a new picture, loaded over the internet.
- `updated` at the top of the file is the date the TVs compare, so move it
  forward whenever you add someone.

## Rules the tests enforce

`./gradlew testDebugUnitTest` checks the file on every push:

- ids are unique, and every father, mother, spouse and relative exists;
- marriages and sideways links are written on both sides;
- everyone can be reached by walking out from Maximilian, so nobody is
  stranded where the remote cannot get to them;
- nobody is their own ancestor;
- living people have no dates;
- a named photograph exists in the app;
- everyone gets a place on screen, nobody overlaps anybody, and nobody is
  left floating with no line joining them to the family.

## Living people

Names and relationships only, no dates. The children get names and parents
and nothing else. Keep it that way.

## The tree on the web

`docs/index.html` is the shareable version, served by GitHub Pages. It draws
the same tree as the TV from `docs/family.json`, which is generated, not
edited by hand:

    python3 tools/build_site.py

That script reads `app/src/main/assets/family.json`, works out everybody's
position with the same rules as `Layout.kt`, and writes `docs/family.json`.
Run it after any change to the family, in the same commit, or the page goes
stale while the TV moves on.

It also decides what a living person is allowed to show on a page that gets
passed around. They keep their name, where they are from and how they are
related. They lose anything dated: birth years, marriage dates, arrival
dates. A fact about a living person that mentions a year or a month is left
out of the site, and the script prints what it held back so the decision is
visible every time it runs.

The page itself carries `noindex, nofollow`, so it is reachable by anyone
holding the link but is not meant to be found by searching.
