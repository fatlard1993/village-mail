# Village Mail

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/village-mail"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Buy a mailbox from the village's Mail Person, write to other players with an item tucked in, and the post comes to you: letters from friends, gifts and visits from the Mail Person, the village's news, and now and then an obituary when a villager you knew dies.

![A letter from Ann open in the mailbox: a note asking you round to the mill on Sunday, one item attached, and buttons to collect it, reply or forward](screenshots/letter.jpg)

## What it does

- **A personal mailbox** is bought from a Mail Person villager for 5 emeralds, and only its owner can open it.
- **A public mailbox** stands at village post offices: write from it to anyone who has played on the server, online or not, with a single item attached. Letters for a player with no mailbox are held at the post rather than lost.
- **The Mail Person** works the public mailbox, sells mailboxes, buys paper, and visits the personal mailboxes of players it knows, with occasional small gifts.
- **The notice board** on the public mailbox shows today's weather and notices of villager deaths nearby, and a mailbox owner who knew a villager that died gets a short letter about it.
- **An unread-mail badge** in the top-right corner of the screen counts what you have not read yet.

## Learn more

- [Features](docs/features.md): both mailboxes, mail held at the post, the notice board, the Mail Person, replies and forwards, village donations, obituaries, the unread badge, mail inside [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) arenas, how many letters a mailbox holds, post offices, and what [Village Quests](https://github.com/fatlard1993/village-quests), [Village Builder](https://github.com/fatlard1993/village-builder) and [Minicraft](https://github.com/fatlard1993/minicraft) add.

## For server owners

### Saving

Mail and mailbox ownership survive server restarts. Mail is saved when the server stops, every 5 minutes, and at once whenever a letter carries an item.

### Pandorical

Village Mail needs [Fabric API](https://modrinth.com/mod/fabric-api) and [Pandorical](https://github.com/fatlard1993/pandorical) on the server, and on every player's own game: a server running it turns away a Java game without it. Every mail screen (mailbox list, message detail, compose, public mailbox and notice board) and the unread badge are Pandorical's, so a player whose game cannot show them gets a chat message, "Mail requires the Pandorical mod on your client.", instead of a screen. Why it is built that way is in [VISION.md](VISION.md).

### Development

Installing is in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
