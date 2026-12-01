package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.DirectorConfig;
import dev.tonyd365.directorsystem.DirectorSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

/**
 * Light beams (Theatrical Extra Lights) only reach a camera picture when Theatrical Boost draws them. Boost is an
 * optional mod; a player who has Theatrical without it is told so, once per game session.
 */
final class BoostNotice {
    static final String LINK = "https://github.com/TonyD365/theatrical-boost/releases";
    private static boolean needed, told;
    private static int ticks;

    private BoostNotice() {
    }

    static boolean needed(boolean theatrical, boolean boost, boolean wanted) {
        return theatrical && !boost && wanted;
    }

    /** Whether the desk's monitor says so too. */
    static boolean shown() {
        return needed;
    }

    static void register(DirectorConfig config) {
        FabricLoader mods = FabricLoader.getInstance();
        needed = needed(mods.isModLoaded("theatrical"), mods.isModLoaded("theatricalboost"), config.boostNotice);
        if (!needed) {
            return;
        }
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            // two seconds after joining, so it doesn't drown in the join messages
            if (!told && mc.player != null && ++ticks > 40) {
                told = true;
                mc.gui.getChat().addMessage(Component.translatable("message.minecraft_live_director_system.boost_needed").withStyle(ChatFormatting.GOLD)
                        .append(" ").append(Component.literal(LINK).withStyle(s -> s.withColor(ChatFormatting.AQUA).withUnderlined(true)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, LINK)))));
                DirectorSystem.LOGGER.info("Theatrical is installed without Theatrical Boost: light beams will be missing from camera pictures ({})", LINK);
            }
        });
    }
}
