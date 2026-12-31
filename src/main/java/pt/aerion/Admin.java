package pt.aerion;

import com.mojang.serialization.JsonOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;
import java.util.function.Predicate;

public class Admin {
    /** Jogadores de quem estamos à espera de uma resposta no chat. */
    private static final Map<UUID, Predicate<String>> ESPERA = new HashMap<>();

    static void perguntar(ServerPlayer p, String pergunta, Predicate<String> resposta) {
        p.closeContainer();
        Loja.msg(p, pergunta + " (escreve no chat, ou \"cancelar\")");
        ESPERA.put(p.getUUID(), resposta);
    }

    /** Devolve true se a mensagem era uma resposta (e não deve aparecer no chat). */
    static boolean responder(ServerPlayer p, String texto) {
        Predicate<String> r = ESPERA.get(p.getUUID());
        if (r == null) return false;
        if (texto.equalsIgnoreCase("cancelar") || !p.hasPermissions(2)) {
            ESPERA.remove(p.getUUID());
            Loja.msg(p, "Cancelado.");
        } else if (r.test(texto.trim())) {
            ESPERA.remove(p.getUUID(), r);
            Dados.guardar();
            Loja.msg(p, "Guardado.");
        } else Loja.msg(p, "Não percebi, tenta outra vez.");
        return true;
    }

    public static void menu(ServerPlayer p, UUID id) {
        Dados.Npc n = Dados.get().npcs.get(id.toString());
        if (n == null) return;
        new Menu("Configurar " + n.nome)
            .botao(10, Items.WRITABLE_BOOK, "Mudar diálogo", () -> perguntar(p, "Novo diálogo?", t -> {
                n.dialogo = t; return true; }), n.dialogo)
            .botao(11, Items.NAME_TAG, "Mudar nome", () -> perguntar(p, "Novo nome?", t -> {
                n.nome = t; NpcManager.renomear(p, id, t); return true; }))
            .botao(12, Items.PLAYER_HEAD, "Mudar skin", () -> {
                if (n.especie != null) { Loja.msg(p, "Só os NPCs humanos têm skin."); return; }
                perguntar(p, "Nick, URL https de um PNG 64x64 (\"slim URL\" para braços finos) ou \"reset\"",
                        t -> skin(p, id, n, t));
            }, n.skin == null || n.skin.isEmpty() ? "Steve" : n.skin)
            .botao(13, Items.EMERALD, "Pôr item à venda", () -> escolherItem(p, id),
                    "Clica num item do teu inventário")
            .botao(14, Items.LAVA_BUCKET, "Retirar item da venda", () -> retirar(p, id))
            .botao(16, Items.CHEST, "Ver a loja", () -> Loja.principal(p, id))
            .botao(28, Items.IRON_SWORD, "Batalha: " + n.batalha, () -> {
                n.batalha = Dados.Batalha.values()[(n.batalha.ordinal() + 1) % 3];
                Dados.guardar(); menu(p, id); }, "Clica para mudar")
            .botao(29, Items.ARMOR_STAND, "Equipa fixa", () -> perguntar(p,
                    "Equipa (até 6), ex: pikachu 30, charizard 50", t -> equipa(n, t)),
                    n.aleatorio ? "Desligada" : String.join(", ", n.equipa))
            .botao(30, Items.ENDER_PEARL, "Equipa aleatória: " + (n.aleatorio ? "SIM" : "NÃO"), () -> {
                if (n.aleatorio) { n.aleatorio = false; Dados.guardar(); menu(p, id); }
                else perguntar(p, "Quantidade, nível mínimo e máximo, ex: 3 20 40", t -> aleatoria(n, t));
            }, n.qtd + " Pokémon, níveis " + n.nivelMin + " a " + n.nivelMax)
            .botao(49, Items.TNT, "Apagar NPC", () -> { p.closeContainer(); NpcManager.apagar(p, id); },
                    "Não há como desfazer")
            .abrir(p);
    }

    static boolean skin(ServerPlayer p, UUID id, Dados.Npc n, String texto) {
        String s = texto.equalsIgnoreCase("reset") ? "" : texto;
        if (!s.isEmpty() && !s.matches("[A-Za-z0-9_]{3,16}") && !s.matches("(slim )?https://\\S+")) return false;
        n.skin = s;
        if (p.serverLevel().getEntity(id) instanceof HumanNpc h) h.setSkin(s);
        return true;
    }

    static boolean equipa(Dados.Npc n, String texto) {
        List<String> nova = new ArrayList<>();
        for (String parte : texto.toLowerCase(Locale.ROOT).split(",")) {
            String[] x = parte.trim().split("\\s+");
            if (x.length != 2 || Precos.especie(x[0]) == null) return false;
            int nivel = numero(x[1]);
            if (nivel < 1 || nivel > 100) return false;
            nova.add(x[0] + " " + nivel);
        }
        if (nova.isEmpty() || nova.size() > 6) return false;
        n.equipa = nova;
        n.aleatorio = false;
        return true;
    }

    static boolean aleatoria(Dados.Npc n, String texto) {
        String[] x = texto.split("\\s+");
        if (x.length != 3) return false;
        int q = numero(x[0]), min = numero(x[1]), max = numero(x[2]);
        if (q < 1 || q > 6 || min < 1 || max > 100 || min > max) return false;
        n.qtd = q; n.nivelMin = min; n.nivelMax = max; n.aleatorio = true;
        return true;
    }

    static int numero(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -999; }
    }

    /** Aceita 5000, 5k, 1.5k ou 1,5k. */
    static long preco(String s) {
        s = s.toLowerCase(Locale.ROOT).replace(',', '.');
        int mult = 1;
        if (s.endsWith("k")) { mult = 1000; s = s.substring(0, s.length() - 1); }
        if (!s.matches("\\d{1,12}(\\.\\d{1,3})?")) return -1;
        return Math.round(Double.parseDouble(s) * mult);
    }

    static void escolherItem(ServerPlayer p, UUID id) {
        new Menu("Clica num item do inventário").inventario(item -> {
            Dados.Npc n = Dados.get().npcs.get(id.toString());
            if (n == null) return;
            perguntar(p, "Preço e stock, ex: 5k -1 (stock -1 = ilimitado)", t -> {
                String[] x = t.split("\\s+");
                if (x.length != 2) return false;
                long preco = preco(x[0]);
                int stock = numero(x[1]);
                if (preco < 0 || (stock != -1 && stock < 1)) return false;
                Dados.Venda v = new Dados.Venda();
                v.item = ItemStack.CODEC.encodeStart(
                        p.registryAccess().createSerializationContext(JsonOps.INSTANCE), item).getOrThrow();
                v.preco = preco;
                v.stock = stock;
                n.vendas.add(v);
                return true;
            });
        }).botao(49, Items.BARRIER, "Voltar", () -> menu(p, id)).abrir(p);
    }

    static void retirar(ServerPlayer p, UUID id) {
        Dados.Npc n = Dados.get().npcs.get(id.toString());
        if (n == null) return;
        Loja.paginas(p, "Clica para retirar", n.vendas, 0, v -> {
            ItemStack s = Loja.ler(p, v.item);
            return Menu.icone(s, s.getHoverName().copy(), "Preço: " + v.preco, "Stock: " + v.stock);
        }, v -> { n.vendas.remove(v); Dados.guardar(); retirar(p, id); }, () -> menu(p, id));
    }
}
