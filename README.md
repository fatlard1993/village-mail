# Village Mail

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/village-mail"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Buy a mailbox from the village's Mail Person, write to other players with an item tucked in, and the post comes to you: letters from friends, gifts and visits from the Mail Person, the village's news, and now and then an obituary when a villager you knew dies.

![A letter from Ann open in the mailbox: a note asking you round to the mill on Sunday, one item attached, and buttons to collect it, reply or forward](screenshots/letter.jpg)

## Features

- **Personal mailbox**: purchasable from a Mail Person villager for 5 emeralds (not craftable); only its owner can open it; shows your unread and read messages, lets you compose new mail
- **Public mailbox**: a workstation block found at village post offices, and now and then on a village street; write a letter to anyone who has played on the server (online or not) and attach a single item
- **Mail held at the post**: letters for a player with no mailbox are held rather than lost; the public mailbox's "Your mail" button hands them over and opens your inbox, and with [Village Quests](https://github.com/fatlard1993/village-quests) installed a Mail Person does the same when asked "Any mail for me?"
- **Village notice board**: the public mailbox's "Notice Board" page shows today's weather and notices of villager deaths within 128 blocks from the last 12 in-game days
- **Mail Person villager profession**: works the public mailbox, sells mailboxes, buys paper, and periodically visits the personal mailboxes of players it knows (has traded with or otherwise holds a good opinion of), no more than once every 5 minutes per mailbox, with occasional small gifts
- **Message replies, forwards, and item collection**: read a letter, collect its attachment, reply, or forward it from the message detail screen
- **Village donations**: when [Village Builder](https://github.com/fatlard1993/village-builder) is installed, the public mailbox's recipient list includes a "Village donation" entry; send it an attached item to donate materials toward village construction, and a short delayed thank-you letter arrives from "The Village". Items the village cannot use come back by mail, and donated food is handed to nearby villagers so they can breed
- **Villager obituaries**: when a villager dies (not when it is zombified), mailbox owners within 128 blocks who knew it receive a short delayed letter about it, and a notice goes up on the nearby notice boards for everyone
- **Unread-mail HUD badge**: a small "✉ X" count appears in the top-right corner of the screen whenever you have unread mail, updating live as messages arrive or are read
- **[PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) arenas**, and any other world whose mod tells Pandorical its ground is thrown away when it is done with: inside one the mail is the arena's own. A mailbox put down there leaves your real one where it is, letters go only to players in the same arena (or to yourself, so a solo arena has something to post), and the Mail Person's gifts stay in the arena's post. Nothing is carried in or out, and it is all forgotten when you leave. The mod ships a PvP Dimensions demo to try it in
- **A mailbox holds 100 letters**: past that the oldest read ones go first. Letters with an item still in them are kept past 100, up to 200, where the oldest go even with their items
- **Post offices**: most villages of any size generate with a post office and its public mailbox
- **With [Village Quests](https://github.com/fatlard1993/village-quests)**: quest offers and reputation-driven consequences can arrive by mail, donations earn village reputation, and the Mail Person gains dialogue
- **With [Village Builder](https://github.com/fatlard1993/village-builder)**: post office structures register into Village Builder's build pools, and construction milestones can notify mailbox-owning players
- **With [Minicraft](https://github.com/fatlard1993/minicraft)**: a post office generated with Minicraft installed has a miniature mailbox in place of one of its two potted plants, and a mailbox and a pile of parcels turn up in Minicraft's dream as miniatures to find

## For server owners

### Saving

Mail and mailbox ownership survive server restarts. Mail is saved when the server stops, every 5 minutes, and at once whenever a letter carries an item.

### Pandorical

Village Mail needs [Fabric API](https://modrinth.com/mod/fabric-api) and [Pandorical](https://github.com/fatlard1993/pandorical) on the server, and every player who wants to use the mail needs Pandorical on their client. Every mail screen (mailbox list, message detail, compose, public mailbox and notice board) and the unread badge are Pandorical's, so a player without it gets a chat message, "Mail requires the Pandorical mod on your client.", instead of a screen. Why it is built that way is in [VISION.md](VISION.md).

### Development

Installing is in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
