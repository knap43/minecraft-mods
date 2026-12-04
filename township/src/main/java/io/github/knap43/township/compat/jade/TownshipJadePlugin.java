package io.github.knap43.township.compat.jade;

import io.github.knap43.township.Township;
import io.github.knap43.township.client.ClientLooks;
import io.github.knap43.township.worker.Job;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.JadeIds;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/**
 * Jade names a hired villager's Township job where it would name the vanilla profession: that is
 * on hold while the villager works for the town, so Jade would call every worker unemployed.
 * Jade finds this class by its annotation and only loads it when Jade is installed.
 */
@WailaPlugin
public final class TownshipJadePlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(WorkerJob.INSTANCE, Villager.class);
    }

    private enum WorkerJob implements IEntityComponentProvider {
        INSTANCE;

        private static final ResourceLocation UID = Township.id("worker_job");

        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
            Job job = ClientLooks.job(accessor.getEntity().getUUID());
            if (job == null) return;
            Component line = Component.translatable("jade.township.job", job.label);
            if (!tooltip.replace(JadeIds.MC_VILLAGER_PROFESSION, line)) tooltip.add(line, UID);
        }

        @Override
        public ResourceLocation getUid() {
            return UID;
        }

        /** After Jade's own profession line, so there is a line to replace. */
        @Override
        public int getDefaultPriority() {
            return 5000;
        }
    }
}
