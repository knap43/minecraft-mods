package io.github.knap43.township.worker;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** A guard's weapon and armour: what counts as better, and how a guard puts it on. */
public final class GuardGear {
    static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private GuardGear() {
    }

    /** Swords and axes are weapons; anything else in hand is not. */
    public static boolean isWeapon(ItemStack s) {
        return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES);
    }

    /** The damage a weapon adds to a bare-handed blow. */
    static double damage(ItemStack s) {
        if (s.isEmpty() || !isWeapon(s)) return 0;
        double[] sum = {0};
        s.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) sum[0] += modifier.amount();
        });
        return sum[0];
    }

    @Nullable
    public static EquipmentSlot slotOf(ItemStack s) {
        if (isWeapon(s)) return EquipmentSlot.MAINHAND;
        if (s.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot().isArmor()) return armor.getEquipmentSlot();
        return null;
    }

    private static double value(ItemStack s) {
        if (s.isEmpty()) return 0;
        if (isWeapon(s)) return damage(s);
        if (s.getItem() instanceof ArmorItem armor) return armor.getDefense() + armor.getToughness() + 0.1;
        return 0;
    }

    /** True if {@code s} would serve the guard better than what it has on in that slot. */
    public static boolean isUpgrade(Villager guard, ItemStack s) {
        EquipmentSlot slot = slotOf(s);
        if (slot == null) return false;
        if (s.isDamageableItem() && s.getDamageValue() >= s.getMaxDamage() - 1) return false;
        return value(s) > value(guard.getItemBySlot(slot));
    }

    /** Puts on anything better from the satchel; what it replaces goes into the satchel instead. */
    static void equipFromSatchel(WorkContext c) {
        for (int i = 0; i < c.inv().getSlots(); i++) {
            ItemStack s = c.inv().getStackInSlot(i);
            if (s.isEmpty() || !isUpgrade(c.villager, s)) continue;
            EquipmentSlot slot = slotOf(s);
            ItemStack old = c.villager.getItemBySlot(slot);
            c.villager.setItemSlot(slot, s.copyWithCount(1));
            // Gear the town paid for is never lost with its guard: it falls where the guard falls.
            c.villager.setDropChance(slot, 2.0F);
            ItemStack rest = s.copy();
            rest.shrink(1);
            c.inv().setStackInSlot(i, rest);
            c.give(old);
        }
    }

    /** Takes off weapon and armour and packs them in the satchel, for a guard leaving the post. */
    static void unequip(WorkContext c) {
        for (EquipmentSlot slot : SLOTS) {
            ItemStack s = c.villager.getItemBySlot(slot);
            if (s.isEmpty()) continue;
            c.villager.setItemSlot(slot, ItemStack.EMPTY);
            c.give(s);
        }
    }

    /** Arms a guard of a generated settlement; bigger places keep better-equipped watches. */
    public static void outfit(Villager guard, int tier) {
        ItemStack[] kit = switch (tier) {
            case 0 -> new ItemStack[]{new ItemStack(Items.STONE_SWORD), new ItemStack(Items.LEATHER_HELMET),
                    new ItemStack(Items.LEATHER_CHESTPLATE), ItemStack.EMPTY, ItemStack.EMPTY};
            case 1 -> new ItemStack[]{new ItemStack(Items.IRON_SWORD), new ItemStack(Items.CHAINMAIL_HELMET),
                    new ItemStack(Items.CHAINMAIL_CHESTPLATE), new ItemStack(Items.LEATHER_LEGGINGS), ItemStack.EMPTY};
            case 2 -> new ItemStack[]{new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_HELMET),
                    new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.CHAINMAIL_LEGGINGS), new ItemStack(Items.CHAINMAIL_BOOTS)};
            default -> new ItemStack[]{new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_HELMET),
                    new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS)};
        };
        for (int i = 0; i < SLOTS.length; i++) {
            if (kit[i].isEmpty()) continue;
            guard.setItemSlot(SLOTS[i], kit[i]);
            guard.setDropChance(SLOTS[i], 0.1F);
        }
    }
}
