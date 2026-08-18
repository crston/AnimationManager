package com.gmail.bobason01;

import com.gmail.bobason01.command.AmCommand;
import com.gmail.bobason01.meg.ModelEngineService;
import com.gmail.bobason01.mythic.MythicBridge;
import com.gmail.bobason01.pack.PackService;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class AnimationManagerPlugin extends JavaPlugin {

    private static AnimationManagerPlugin instance;
    private ModelEngineService modelEngineService;
    private PackService packService;
    private MythicBridge mythicBridge;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        if (Bukkit.getPluginManager().getPlugin("ModelEngine") == null) {
            getLogger().severe("ModelEngine is required. Disabling AnimationManager.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        this.modelEngineService = new ModelEngineService(this);
        this.modelEngineService.reloadFromConfig();

        this.packService = new PackService(this);
        // Import after a short delay so ModelEngine finishes bootstrapping.
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (packService != null) {
                packService.reload();
            }
        }, 40L);

        AmCommand command = new AmCommand(this);
        var am = getCommand("am");
        if (am != null) {
            am.setExecutor(command);
            am.setTabCompleter(command);
        }

        if (Bukkit.getPluginManager().getPlugin("MythicMobs") != null) {
            this.mythicBridge = new MythicBridge(this);
            this.mythicBridge.register();
            getLogger().info("MythicMobs hook enabled (amstate + MEG native state).");
        }

        getServer().getScheduler().runTaskTimerAsynchronously(this, () -> {
            long now = System.currentTimeMillis();
            ModelEngineService service = this.modelEngineService;
            if (service != null) {
                service.sweepCache(now);
            }
        }, 20L * 30L, 20L * 30L);

        getLogger().info("AnimationManager enabled. Pack folder will load shortly.");
    }

    @Override
    public void onDisable() {
        if (mythicBridge != null) {
            mythicBridge.unregister();
            mythicBridge = null;
        }
        if (modelEngineService != null) {
            modelEngineService.shutdown();
            modelEngineService = null;
        }
        packService = null;
        instance = null;
    }

    public static AnimationManagerPlugin get() {
        return instance;
    }

    public ModelEngineService getModelEngineService() {
        return modelEngineService;
    }

    public PackService getPackService() {
        return packService;
    }

    public void reloadPlugin() {
        reloadConfig();
        modelEngineService.reloadFromConfig();
        packService.reload();
    }
}
