package pt.aerion;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.tms.TechnicalMachine;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Method;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

public class Loja {
    static void msg(ServerPlayer p, String t) { p.sendSystemMessage(Component.literal(t)); }

    public static void principal(ServerPlayer p, UUID id) {
        Dados.Npc npc = Dados.get().npcs.get(id.toString());
        if (npc == null) return;
        Menu m = new Menu(npc.nome + " | Saldo: " + Dados.saldo(p.getUUID()))
            .botao(20, Items.SLIME_BALL, "Comprar Pokémon", () -> categorias(p, id))
            .botao(22, Items.MUSIC_DISC_CAT, "Comprar TMs", () -> tipos(p, id))
            .botao(24, Items.CHEST, "Comprar itens", () -> itens(p, id, 0));
        if (npc.batalha == Dados.Batalha.BOTAO)
            m.botao(40, Items.IRON_SWORD, "Batalhar", () -> { p.closeContainer(); Batalha.iniciar(p, id); });
        m.abrir(p);
    }

    /** Lista com páginas: 45 por página, navegação na última linha. */
    static <T> void paginas(ServerPlayer p, String titulo, List<T> lista, int pag,
                            Function<T, ItemStack> icone, Consumer<T> escolher, Runnable voltar) {
        Menu m = new Menu(titulo);
        for (int i = 0; i < 45 && pag * 45 + i < lista.size(); i++) {
            T t = lista.get(pag * 45 + i);
            m.botao(i, icone.apply(t), () -> escolher.accept(t));
        }
        if (pag > 0) m.botao(45, Items.ARROW, "Anterior",
                () -> paginas(p, titulo, lista, pag - 1, icone, escolher, voltar));
        if ((pag + 1) * 45 < lista.size()) m.botao(53, Items.ARROW, "Seguinte",
                () -> paginas(p, titulo, lista, pag + 1, icone, escolher, voltar));
        m.botao(49, Items.BARRIER, "Voltar", voltar).abrir(p);
    }

    // ---------- Pokémon ----------
    static void categorias(ServerPlayer p, UUID id) {
        Menu m = new Menu("Pokémon: categorias");
        int slot = 10;
        for (Precos.Categoria c : Precos.Categoria.values()) {
            m.botao(slot, Items.BOOK, c.nome, () -> {
                List<Species> l = Precos.especies().stream().filter(s -> Precos.categoria(s) == c).toList();
                paginas(p, c.nome, l, 0,
                        s -> Menu.icone(PokemonItem.from(s, Set.of(), 1, null), s.getTranslatedName()),
                        s -> escaloes(p, id, s, c), () -> categorias(p, id));
            });
            slot += (slot % 9 == 7) ? 3 : 1;
        }
        m.botao(49, Items.BARRIER, "Voltar", () -> principal(p, id)).abrir(p);
    }

    static void escaloes(ServerPlayer p, UUID id, Species s, Precos.Categoria c) {
        Menu m = new Menu("Escolhe o escalão");
        for (int i = 0; i < 4; i++) {
            int[] e = Precos.ESCALOES[i];
            int preco = c.precos[i];
            m.botao(19 + i * 2, Items.EXPERIENCE_BOTTLE, "Nível " + e[0] + " a " + e[1],
                    () -> niveis(p, id, s, c, e, preco), "Preço: " + preco);
        }
        m.botao(49, Items.BARRIER, "Voltar", () -> categorias(p, id)).abrir(p);
    }

    static void niveis(ServerPlayer p, UUID id, Species s, Precos.Categoria c, int[] e, int preco) {
        Menu m = new Menu("Nível exato (preço " + preco + ")");
        for (int nivel = e[0]; nivel <= e[1]; nivel++) {
            int n = nivel;
            m.botao(n - e[0], Items.PAPER, "Nível " + n, () -> comprarPokemon(p, s, n, preco));
        }
        m.botao(49, Items.BARRIER, "Voltar", () -> escaloes(p, id, s, c)).abrir(p);
    }

    static void comprarPokemon(ServerPlayer p, Species s, int nivel, int preco) {
        p.closeContainer();
        if (Dados.saldo(p.getUUID()) < preco) { msg(p, "Não tens dinheiro suficiente."); return; }
        Pokemon pk = PokemonProperties.Companion
                .parse(s.getResourceIdentifier() + " level=" + nivel).create(p);
        if (!PlayerExtensionsKt.party(p).add(pk)) { msg(p, "Não tens espaço na equipa nem no PC."); return; }
        Dados.pagar(p.getUUID(), preco);
        msg(p, "Compraste um Pokémon de nível " + nivel + " por " + preco + ".");
    }

    // ---------- TMs ----------
    record Tm(ItemStack item, String golpe, long preco) {}

    static void tipos(ServerPlayer p, UUID id) {
        String[] nomes = {"Normal", "Fogo", "Água", "Erva", "Elétrico", "Gelo", "Lutador", "Venenoso",
                "Terrestre", "Voador", "Psíquico", "Inseto", "Pedra", "Fantasma", "Dragão", "Sombrio", "Aço", "Fada"};
        ElementalType[] tipos = {ElementalTypes.NORMAL, ElementalTypes.FIRE, ElementalTypes.WATER,
                ElementalTypes.GRASS, ElementalTypes.ELECTRIC, ElementalTypes.ICE, ElementalTypes.FIGHTING,
                ElementalTypes.POISON, ElementalTypes.GROUND, ElementalTypes.FLYING, ElementalTypes.PSYCHIC,
                ElementalTypes.BUG, ElementalTypes.ROCK, ElementalTypes.GHOST, ElementalTypes.DRAGON,
                ElementalTypes.DARK, ElementalTypes.STEEL, ElementalTypes.FAIRY};
        Menu m = new Menu("TMs: tipos");
        for (int i = 0; i < tipos.length; i++) {
            ElementalType t = tipos[i];
            String nome = nomes[i];
            boolean dragao = i == 14;
            m.botao(9 + i, Items.ENCHANTED_BOOK, nome, () -> paginas(p, "TMs " + nome, tms(t, dragao), 0,
                    tm -> Menu.icone(tm.item(), nomeGolpe(tm), "Preço: " + tm.preco()),
                    tm -> comprarTm(p, tm), () -> tipos(p, id)));
        }
        m.botao(49, Items.BARRIER, "Voltar", () -> principal(p, id)).abrir(p);
    }

    static Component nomeGolpe(Tm tm) {
        MoveTemplate g = Moves.INSTANCE.getByName(tm.golpe());
        return g != null ? g.getDisplayName() : tm.item().getHoverName();
    }

    static List<Tm> tms(ElementalType tipo, boolean dragao) {
        List<Tm> lista = new ArrayList<>();
        TechnicalMachine[] todas = TechnicalMachine.Companion
                .filterTms(null, tipo, null, null, true).toArray(TechnicalMachine[]::new);
        for (TechnicalMachine t : todas) {
            MoveTemplate g = golpeDe(t);
            String nome = g == null ? "" : g.getName();
            double poder = g == null ? 80 : g.getPower();
            lista.add(new Tm(t.createItemStack(), nome, Precos.tm(nome, poder, dragao)));
        }
        lista.sort(Comparator.comparingLong(Tm::preco));
        return lista;
    }

    /** Descobre o golpe de uma TM sem depender do nome exato do campo na versão do Cobblemon. */
    static MoveTemplate golpeDe(TechnicalMachine tm) {
        List<Method> metodos = new ArrayList<>(Arrays.asList(tm.getClass().getMethods()));
        metodos.sort(Comparator.comparingInt(x -> x.getName().toLowerCase().contains("move") ? 0 : 1));
        for (Method x : metodos) {
            if (x.getParameterCount() != 0 || !x.getName().startsWith("get") || x.getName().equals("getClass")) continue;
            try {
                Object v = x.invoke(tm);
                if (v instanceof MoveTemplate g) return g;
                if (v == null) continue;
                String s = v.toString();
                MoveTemplate g = Moves.INSTANCE.getByName(s.substring(s.lastIndexOf(':') + 1));
                if (g != null) return g;
            } catch (ReflectiveOperationException ignored) { }
        }
        return null;
    }

    static void comprarTm(ServerPlayer p, Tm tm) {
        if (!Dados.pagar(p.getUUID(), tm.preco())) { msg(p, "Não tens dinheiro suficiente."); return; }
        p.getInventory().placeItemBackInInventory(tm.item().copy());
        msg(p, "TM comprada por " + tm.preco() + ".");
    }

    // ---------- Itens postos à venda ----------
    static ItemStack ler(ServerPlayer p, JsonElement json) {
        return ItemStack.CODEC.parse(p.registryAccess().createSerializationContext(JsonOps.INSTANCE), json)
                .result().orElse(ItemStack.EMPTY);
    }

    static void itens(ServerPlayer p, UUID id, int pag) {
        Dados.Npc npc = Dados.get().npcs.get(id.toString());
        if (npc == null) return;
        paginas(p, "Itens à venda", npc.vendas, pag, v -> {
            ItemStack s = ler(p, v.item);
            String resta = v.stock < 0 ? "Ilimitado"
                    : "Ainda podes comprar: " + Math.max(0, v.stock - v.compras.getOrDefault(p.getStringUUID(), 0));
            return Menu.icone(s, s.getHoverName().copy(), "Preço: " + v.preco, resta);
        }, v -> {
            int ja = v.compras.getOrDefault(p.getStringUUID(), 0);
            ItemStack s = ler(p, v.item);
            if (s.isEmpty()) msg(p, "Esse item já não existe.");
            else if (v.stock >= 0 && ja >= v.stock) msg(p, "Já atingiste o limite deste item.");
            else if (!Dados.pagar(p.getUUID(), v.preco)) msg(p, "Não tens dinheiro suficiente.");
            else {
                v.compras.put(p.getStringUUID(), ja + 1);
                Dados.guardar();
                p.getInventory().placeItemBackInInventory(s);
                msg(p, "Compra feita.");
            }
            itens(p, id, 0);
        }, () -> principal(p, id));
    }
}
