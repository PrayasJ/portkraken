# Showing PortKraken's games in a frontend

PortKraken lists the PC games installed on the device, so that a frontend can show them with their art and start them.
Native ports are ordinary Android apps and are not listed here.

## Ask for access

```xml
<uses-permission android:name="io.github.prayasj.portkraken.permission.READ_LIBRARY" />
<queries>
    <package android:name="io.github.prayasj.portkraken" />
</queries>
```

Request the permission at run time; Android asks the player. Install order matters: if the frontend was installed
before PortKraken, the request still works once PortKraken is there.

## Read the list

Query `content://io.github.prayasj.portkraken.library/games`. One row per installed game:

| Column | Type | Meaning |
|---|---|---|
| `key` | text | Stable id, `store:id` |
| `title` | text | Name |
| `store` | text | Where it came from, the part of `key` before the colon |
| `link` | text | Starts the game (below) |
| `component` | text | Activity to send `link` to |
| `cover` | text, may be null | Box art URL |
| `hero` | text, may be null | Wide background URL |
| `screenshots` | text, may be null | URLs, one per line |
| `description` | text, may be null | Short description |
| `genres` | text, may be null | One per line |
| `developer`, `publisher` | text, may be null | |
| `released` | integer, may be null | Seconds since 1970 |
| `controller` | integer, may be null | 2 full support, 1 partial, 0 none stated |
| `last_played` | integer, may be null | Milliseconds since 1970, when PortKraken has it |

Pictures are web addresses: load and cache them yourself. The details are what PortKraken has fetched so far, so treat
every nullable column as optional. Rows are not sorted or filtered by the query arguments.

## Start a game

```kotlin
startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setComponent(ComponentName.unflattenFromString(component)))
```
