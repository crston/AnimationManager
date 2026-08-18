package com.gmail.bobason01;

import com.gmail.bobason01.command.AmCommand;
import com.gmail.bobason01.mythic.MythicBridge;
import com.gmail.bobason01.pack.PackService;
import com.gmail.bobason01.runtime.AnimEngine;
import com.gmail.bobason01.skin.PixelPackGenerator;
import com.gmail.bobason01.skin.SkinCache;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class AnimationManagerPlugin extends JavaPlugin {

    private static AnimationManagerPlugin instance;
    private PackService packService;
    private SkinCache skinCache;
    private AnimEngine animEngine;
    private MythicBridge mythicBridge;
    private PixelPackGenerator packGenerator;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        this.packService = new PackService(this);
        this.packService.reload();

        this.skinCache = new SkinCache(this);
        this.skinCache.reload();
        this.skinCache.register();

        this.packGenerator = new PixelPackGenerator(this);
        this.packGenerator.generateAsync();

        this.animEngine = new AnimEngine(this, packService, skinCache);
        this.animEngine.start();

        AmCommand command = new AmCommand(this);
        var am = getCommand("am");
        if (am != null) {
            am.setExecutor(command);
            am.setTabCompleter(command);
        }

        if (Bukkit.getPluginManager().getPlugin("MythicMobs") != null) {
            this.mythicBridge = new MythicBridge(this);
            this.mythicBridge.register();
            getLogger().info("MythicMobs hook enabled (am{m=model.anim}).");
        }

        getLogger().info("AnimationManager enabled.");
    }

    @Override
    public void onDisable() {
        if (mythicBridge != null) {
            mythicBridge.unregister();
            mythicBridge = null;
        }
        if (animEngine != null) {
            animEngine.shutdown();
            animEngine = null;
        }
        if (skinCache != null) {
            skinCache.shutdown();
            skinCache = null;
        }
        packService = null;
        instance = null;
    }

    public static AnimationManagerPlugin get() {
        return instance;
    }

    public PackService getPackService() {
        return packService;
    }

    public AnimEngine getAnimEngine() {
        return animEngine;
    }

    public SkinCache getSkinCache() {
        return skinCache;
    }

    public void reloadPlugin() {
        reloadConfig();
        packService.reload();
        skinCache.reload();
        animEngine.reloadFromConfig();
        packGenerator.generateAsync();
        if (mythicBridge != null) {
            mythicBridge.scheduleSync();
        }
    }
}
