# Script repositories

Warlock can download scripts, and keep them up to date, from a list of repositories. It starts out
with [WarlockFE/scripts](https://github.com/WarlockFE/scripts); you can add others, or remove it.

## Downloading scripts

Type these in a game:

| Command | What it does |
| --- | --- |
| `/script search [text]` | Shows the scripts you can download, with a link to install each |
| `/script install <name>` | Downloads a script; `... from <repository>` says which, when two have one of that name |
| `/script list` | Shows the scripts you have downloaded |
| `/script update [name]` | Updates one script, or all of them |
| `/script remove <name>` | Removes a script, and the libraries nothing else uses |
| `/script repo` | Shows your repositories |
| `/script repo add <address>` | Adds one: `owner/repository` on GitHub, or an `https` address |
| `/script repo remove <address>` | Removes one; scripts from it stay, but aren't updated any more |
| `/script autoupdate [on \| off]` | Whether scripts are updated each time Warlock starts, which they are at first |

The repositories and the automatic updates are in the General settings too. A downloaded script is
run by its name, as any other script is. A script of your own with the same name is run instead.

A script is its author's work, not Warlock's, and it plays your character, so add only repositories
whose authors you trust. A script can't use `/script` itself, so what is downloaded is up to you.

If you change a downloaded script, it isn't updated over your changes. `/script install <name>` puts
the repository's version back, keeping yours beside it with `.bak` at the end of its name.

Downloaded scripts are in `script-repositories` in Warlock's data folder, a folder for each
repository. A private GitHub repository can't be read.

## Publishing a repository

A repository is a folder of files on the web: a public GitHub repository, read from its default
branch or from the branch in a `https://github.com/owner/repository/tree/branch` address, or any
folder served over `https`. To try one on your own machine, `http://localhost:8000` works too.

At its root is an index, `warlock-scripts.json`:

```json
{
  "format": 1,
  "scripts": [
    {
      "file": "scripts/go2.lua",
      "description": "Walks to a room",
      "files": ["lib/map.lua"]
    }
  ],
  "files": {
    "scripts/go2.lua": { "sha256": "9f86d081884c7d65...", "size": 21840 },
    "lib/map.lua": { "sha256": "60303ae22b998861...", "size": 9310 }
  }
}
```

- `scripts` has each script to offer. `file` is the script itself, at the root or in `scripts/`; its
  name without the extension is what it is installed and run by. `files` are the others it needs.
- `files` has the SHA-256 and the size in bytes of every file named in `scripts`. A script is updated
  when a hash changes, so there are no version numbers. A file that doesn't match its hash is refused.
- Paths are from the root, with `/` between folders, and use letters, digits, `.`, `_` and `-`. No
  part of one starts or ends with a dot.

The files are put on disk in the same places. `tools/index.rb` in
[WarlockFE/scripts](https://github.com/WarlockFE/scripts) writes the index for a repository laid out
like that one.
