package br.net.fabiozumbi12.PixelAutoMessages;

import com.google.inject.Inject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.apache.logging.log4j.Logger;
import org.spongepowered.api.Server;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.config.DefaultConfig;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.lifecycle.RefreshGameEvent;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;
import org.spongepowered.api.event.lifecycle.StartedEngineEvent;
import org.spongepowered.api.event.lifecycle.StoppingEngineEvent;
import org.spongepowered.api.scheduler.ScheduledTask;
import org.spongepowered.api.scheduler.Task;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.hocon.HoconConfigurationLoader;
import org.spongepowered.plugin.PluginContainer;
import org.spongepowered.plugin.builtin.jvm.Plugin;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Sends the messages in config/pixelautomessages/pixelautomessages.conf to the online players, one every
 * {@code configs.interval} seconds, in order or at random.
 *
 * <p>Ported to SpongeAPI 21 by AlmuraDev; the config file is the same as the SpongeAPI 7 version's.</p>
 */
@Plugin("pixelautomessages")
public class PixelAutoMessages {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final PluginContainer plugin;
    private final Logger logger;
    private final Path configFile;

    private CommentedConfigurationNode config;
    private ScheduledTask task;
    private int index = 0;

    @Inject
    public PixelAutoMessages(PluginContainer plugin, Logger logger, @DefaultConfig(sharedRoot = false) Path configFile) {
        this.plugin = plugin;
        this.logger = logger;
        this.configFile = configFile;
    }

    @Listener
    public void onRegisterCommands(RegisterCommandEvent<Command.Parameterized> event) {
        Command.Parameterized reload = Command.builder()
                .shortDescription(Component.text("Use to reload messages from file."))
                .permission("pam.cmd.reload")
                .executor(ctx -> {
                    reload();
                    ctx.sendMessage(toText("&a[PixelAutoMessages] Messages reloaded!"));
                    return CommandResult.success();
                })
                .build();
        Command.Parameterized pam = Command.builder()
                .shortDescription(Component.text("PixelAutoMessages commands."))
                .permission("pam.cmd.reload")
                .addChild(reload, "reload")
                .executor(ctx -> CommandResult.error(toText("[PixelAutoMessages] Use /pam reload to reload the messages")))
                .build();
        event.register(this.plugin, pam, "pam");
    }

    @Listener
    public void onServerStarted(StartedEngineEvent<Server> event) {
        reload();
        this.logger.info("PixelAutoMessages enabled!");
    }

    @Listener
    public void onRefresh(RefreshGameEvent event) {
        if (Sponge.isServerAvailable()) {
            reload();
        }
    }

    @Listener
    public void onServerStopping(StoppingEngineEvent<Server> event) {
        cancelTask();
        this.logger.info("PixelAutoMessages disabled!");
    }

    private void reload() {
        initConfig();
        initMessages();
    }

    private void cancelTask() {
        if (this.task != null) {
            this.task.cancel();
            this.task = null;
        }
    }

    private void initMessages() {
        this.logger.info("Reloading tasks...");
        if (this.task != null) {
            cancelTask();
            this.logger.info("-> Task stopped");
        }
        if (this.config == null) {
            return;
        }

        final int interval = Math.max(1, this.config.node("configs", "interval").getInt(60));
        final String prefix = this.config.node("configs", "prefix").getString("");
        final boolean random = this.config.node("configs", "random").getBoolean(false);
        final List<CommentedConfigurationNode> messages = messageNodes();
        this.index = 0;

        this.task = Sponge.server().scheduler().submit(Task.builder()
                .plugin(this.plugin)
                .interval(Duration.ofSeconds(interval))
                .execute(() -> {
                    if (messages.isEmpty()) {
                        return;
                    }
                    if (this.index >= messages.size()) {
                        this.index = 0;
                    }
                    CommentedConfigurationNode message = messages.get(random
                            ? ThreadLocalRandom.current().nextInt(messages.size())
                            : this.index);
                    this.index = (this.index + 1) % messages.size();
                    send(prefix, message);
                })
                .build());

        this.logger.info("-> Task started ({} messages, every {} seconds)", messages.size(), interval);
    }

    /**
     * The message entries, ordered by their number key ("0", "1", ... "10"), with any other keys after them.
     */
    private List<CommentedConfigurationNode> messageNodes() {
        List<CommentedConfigurationNode> messages = new ArrayList<>();
        for (CommentedConfigurationNode node : this.config.node("messages").childrenMap().values()) {
            if (node.isMap()) {
                messages.add(node);
            }
        }
        messages.sort(Comparator.comparingLong((CommentedConfigurationNode n) -> numberKey(n.key()))
                .thenComparing(n -> String.valueOf(n.key())));
        return messages;
    }

    private static long numberKey(Object key) {
        try {
            return Long.parseLong(String.valueOf(key).trim());
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }

    private void send(String prefix, CommentedConfigurationNode node) {
        final String msg = node.node("a-message").getString("");
        final int players = node.node("b-players-online").getInt(0);
        final String perm = node.node("c-permission").getString("");
        final String hover = node.node("d-on-hover").getString("");
        final String scmd = node.node("e-suggest-cmd").getString("");
        final String cmd = node.node("f-click-cmd").getString("");
        final String url = node.node("g-click-url").getString("");

        Collection<ServerPlayer> online = Sponge.server().onlinePlayers();
        if (players != 0 && online.size() < players) {
            return;
        }

        for (ServerPlayer p : online) {
            if (!perm.isEmpty() && !p.hasPermission(perm)) {
                continue;
            }
            final String name = p.name();
            TextComponent.Builder send = Component.text().append(toText(prefix + msg.replace("{player}", name)));

            if (!hover.isEmpty()) {
                send.hoverEvent(HoverEvent.showText(toText(hover.replace("{player}", name))));
            }
            // Only one click per message: as before, a suggested command wins over a url, which wins over a command
            if (!cmd.isEmpty()) {
                send.clickEvent(ClickEvent.runCommand(slashed(cmd.replace("{player}", name))));
            }
            if (!url.isEmpty()) {
                try {
                    URI uri = URI.create(url.replace("{player}", name));
                    if (uri.getScheme() != null) {
                        send.clickEvent(ClickEvent.openUrl(uri.toString()));
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (!scmd.isEmpty()) {
                send.clickEvent(ClickEvent.suggestCommand(slashed(scmd.replace("{player}", name))));
            }

            p.sendMessage(send.build());
        }
    }

    private static String slashed(String command) {
        return command.startsWith("/") ? command : "/" + command;
    }

    private void initConfig() {
        this.logger.info("-> Config module");
        try {
            Files.createDirectories(this.configFile.getParent());
            if (!Files.exists(this.configFile)) {
                this.logger.info("Creating config file...");
            }

            HoconConfigurationLoader loader = HoconConfigurationLoader.builder().path(this.configFile).build();
            CommentedConfigurationNode root = loader.load();

            setDefault(root.node("configs", "prefix"), "&7[&aAutoMessage&7]&r ");
            setDefault(root.node("configs", "interval"), 60);
            setDefault(root.node("configs", "random"), false);

            root.node("messages").comment("Set you messages here! Follow the example and add numbers as index for more messages. \n"
                    + "All fields (except permission) accept the player placeholder {player}.\n"
                    + "\n"
                    + "Note: Use the fields 'click-cmd', 'click-url' and 'suggest-cmd' one at time.");
            if (!root.node("messages").isMap()) {
                CommentedConfigurationNode def = root.node("messages", "0");
                def.node("a-message").comment("Any colored message to send to server")
                        .set("&aThis is the default message. &6Change me now {player}!");
                def.node("b-players-online").comment("Players online needed to show this message. Set 0 always show.")
                        .set(0);
                def.node("c-permission").comment("Set permissions needed to player receive this message. Leave blank to disable.")
                        .set("");
                def.node("d-on-hover").comment("Colored hover message.")
                        .set("&7Hi {player}, i am a hover message!");
                def.node("f-click-cmd").comment("Command to run on click.")
                        .set("say Commands work {player}!");
                def.node("g-click-url").comment("Open a url on click.")
                        .set("http://google.com");
                def.node("e-suggest-cmd").comment("Print a command on player chat.")
                        .set("msg {player} private message to me?");
            }

            loader.save(root);
            this.config = root;
        } catch (IOException e) {
            this.logger.error("Could not load {}", this.configFile, e);
        }
    }

    private static void setDefault(CommentedConfigurationNode node, Object value) throws ConfigurateException {
        if (node.virtual()) {
            node.set(value);
        }
    }

    public static Component toText(String str) {
        if (str == null || str.isEmpty()) {
            return Component.empty();
        }
        return LEGACY.deserialize(str.replace('§', '&'));
    }
}
