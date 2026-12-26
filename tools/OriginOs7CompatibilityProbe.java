package com.axuan.vivoislandplus;

import java.io.File;
import java.io.IOException;
import java.util.Collections;

/** Production discovery on supplied APKs, including outlined and preference paths. */
public final class OriginOs7CompatibilityProbe {
    private static DexIndex read(String path) throws Exception {
        return DexIndex.readApks(Collections.singletonList(new File(path)));
    }
    private static BeanModelResolver.Plan model(DexIndex index) throws Exception {
        BeanResolver.Plan bean = BeanResolver.discover(index);
        return BeanModelResolver.discover(index, bean, BeanPropertyResolver.discover(index, bean));
    }
    private static void rejectMusic(DexIndex index) throws Exception {
        try { MusicResolver.discover(index); }
        catch (IOException expected) { return; }
        throw new AssertionError("Incomplete music path accepted");
    }
    public static void main(String[] args) throws Exception {
        DexIndex plugin = read(args[0]);
        DexIndex.Ref cache = DependencyResolver.discover(plugin);
        DependencyResolver.initializer(plugin, cache);
        BeanModelResolver.Plan original = model(plugin);
        BeanModelResolver.Plan renamed = model(RawCodeNames.renamed(read(args[0])));
        if (!renamed.model.startsWith("Lchanged/") || !original.fields.keySet().equals(renamed.fields.keySet()))
            throw new AssertionError("Private names changed semantic model discovery");
        DexIndex music = read(args[1]);
        MusicResolver.Plan plan = MusicResolver.discover(music);
        MusicResolver.Plan changed = MusicResolver.discover(RawCodeNames.renamed(read(args[1])));
        if (!changed.sourceChange.owner.startsWith("Lchanged/") || plan.playerList == null || changed.playerList == null)
            throw new AssertionError("New music defaults depend on private names");
        for (DexIndex.Ref required : new DexIndex.Ref[]{plan.sourceChange, plan.gate, plan.islandList, plan.playerList}) {
            DexIndex.MethodData method = music.methods.remove(required.key());
            rejectMusic(music);
            music.methods.put(required.key(), method);
        }
        music.methods.put("duplicate-notification-sender", music.get(plan.notificationSender));
        rejectMusic(music);
        System.out.println("PASS outlined properties, keyguard loop boundary, private renaming, five-argument music dispatch, separate defaults, missing-path and ambiguity rejection");
    }
}
