package app.larp.rpc;

import static app.larp.rpc.Rules.*;

import java.util.*;

/** Optional read-only smoke check against Roblox's public catalog. */
public final class RobloxCatalog {
  public static void main(String[] args) throws Exception {
    List<Roblox.Game> found = Roblox.search("Blox Fruits");
    if (found.stream().noneMatch(g -> g.universe == 994732206L && g.place == 2753915549L))
      throw new AssertionError("Search did not return expected game");
    Roblox.Game game = Roblox.resolve(0, 2753915549L, true);
    if (game == null
        || game.universe != 994732206L
        || game.place != 2753915549L
        || game.icon.isEmpty()) throw new AssertionError("Game missing");
    byte[] cover = Roblox.cover(game.icon);
    if (cover == null) throw new AssertionError("Cover missing");
    System.out.println(
        "Found "
            + found.size()
            + " games. Resolved "
            + game.title
            + " by "
            + game.creator
            + " and decoded PNG header, "
            + cover.length
            + " bytes.");
    System.out.println("Public page " + game.url());
    Roblox.Game chess = Roblox.resolve(10773907070L, 0, true);
    if (chess == null || chess.place != 130878180532794L || chess.title.isEmpty())
      throw new AssertionError("RoChess lookup missing");
    System.out.println(chess.title + " by " + chess.creator + " at " + chess.url());
  }
}
