package pt.aerion;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.*;
import java.util.function.Consumer;

/** Menu tipo baú feito no servidor: nada se pode tirar, cada botão executa uma ação. */
public class Menu {
    private final String titulo;
    private final SimpleContainer caixa = new SimpleContainer(54);
    private final Map<Integer, Runnable> acoes = new HashMap<>();
    private Consumer<ItemStack> aoClicarInventario;

    public Menu(String titulo) { this.titulo = titulo; }

    public static ItemStack icone(ItemStack base, Component nome, String... linhas) {
        ItemStack s = base.copy();
        s.set(DataComponents.CUSTOM_NAME, nome);
        List<Component> lore = new ArrayList<>();
        for (String l : linhas) lore.add(Component.literal(l));
        s.set(DataComponents.LORE, new ItemLore(lore));
        return s;
    }

    public Menu botao(int slot, ItemStack icone, Runnable acao) {
        caixa.setItem(slot, icone);
        acoes.put(slot, acao);
        return this;
    }

    public Menu botao(int slot, Item item, String nome, Runnable acao, String... linhas) {
        return botao(slot, icone(new ItemStack(item), Component.literal(nome), linhas), acao);
    }

    public Menu inventario(Consumer<ItemStack> c) { aoClicarInventario = c; return this; }

    public void abrir(ServerPlayer jogador) {
        // Adiar um tick evita abrir um menu a meio do clique noutro
        jogador.server.execute(() -> jogador.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new Ecra(id, inv), Component.literal(titulo))));
    }

    private class Ecra extends ChestMenu {
        Ecra(int id, Inventory inv) { super(MenuType.GENERIC_9x6, id, inv, caixa, 6); }

        @Override
        public void clicked(int slot, int botao, ClickType tipo, Player p) {
            if (tipo == ClickType.PICKUP && slot >= 0 && slot < 54) {
                Runnable r = acoes.get(slot);
                if (r != null) r.run();
            } else if (tipo == ClickType.PICKUP && slot >= 54 && slot < slots.size() && aoClicarInventario != null) {
                ItemStack s = slots.get(slot).getItem();
                if (!s.isEmpty()) aoClicarInventario.accept(s.copy());
            }
            sendAllDataToRemote();
        }

        @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
        @Override public boolean stillValid(Player p) { return true; }
    }
}
