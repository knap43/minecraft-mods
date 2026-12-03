package io.github.knap43.township.client;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

import java.util.Set;

/**
 * Villagers look like people, so they stop "hrmm"-ing: their chatter, trade grunts and
 * celebrations are silenced, and they cry out in pain like players do. Workstation sounds stay.
 */
final class VillagerVoices {
    private static final Set<ResourceLocation> SILENCED = Set.of(
            SoundEvents.VILLAGER_AMBIENT.getLocation(),
            SoundEvents.VILLAGER_YES.getLocation(),
            SoundEvents.VILLAGER_NO.getLocation(),
            SoundEvents.VILLAGER_TRADE.getLocation(),
            SoundEvents.VILLAGER_CELEBRATE.getLocation());
    private static final RandomSource RANDOM = RandomSource.create();

    private VillagerVoices() {
    }

    static void onSound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null) return;
        ResourceLocation id = sound.getLocation();
        if (SILENCED.contains(id)) {
            event.setSound(null);
        } else if (id.equals(SoundEvents.VILLAGER_HURT.getLocation())) {
            event.setSound(human(SoundEvents.PLAYER_HURT, sound));
        } else if (id.equals(SoundEvents.VILLAGER_DEATH.getLocation())) {
            event.setSound(human(SoundEvents.PLAYER_DEATH, sound));
        }
    }

    private static SoundInstance human(SoundEvent event, SoundInstance original) {
        return new SimpleSoundInstance(event, original.getSource(), 1.0F, 0.9F + RANDOM.nextFloat() * 0.2F, RANDOM,
                original.getX(), original.getY(), original.getZ());
    }
}
