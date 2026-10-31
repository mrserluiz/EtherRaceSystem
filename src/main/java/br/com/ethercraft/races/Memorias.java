package br.com.ethercraft.races;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

final class Memorias implements Listener {
    private final EtherRaceSystem plugin;
    private final Map<UUID, Set<UUID>> vinculos = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> ultimas = new ConcurrentHashMap<>();
    private volatile Map<UUID, String> nomes = Map.of();
    private volatile List<String> termos = List.of(), pistas = List.of(), frases = List.of();
    Memorias(EtherRaceSystem plugin) { this.plugin = plugin; }
    void carregar() {
        vinculos.clear();
        var sec = plugin.dados.getConfigurationSection("compulsoes");
        if (sec != null) for (String id : sec.getKeys(false)) {
            try {
                Set<UUID> origens = new HashSet<>();
                for (String origem : plugin.dados.getStringList("compulsoes." + id)) origens.add(UUID.fromString(origem));
                vinculos.put(UUID.fromString(id), Set.copyOf(origens));
            } catch (IllegalArgumentException ex) { plugin.getLogger().warning("Compulsão inválida ignorada: " + id); }
        }
        termos = List.copyOf(plugin.getConfig().getStringList("compulsao.termos"));
        pistas = List.copyOf(plugin.getConfig().getStringList("compulsao.pistas_com_nome"));
        frases = List.copyOf(plugin.getConfig().getStringList("compulsao.frases"));
        atualizarNomes();
    }
    void atualizarNomes() {
        Map<UUID, String> copia = new HashMap<>();
        var sec = plugin.dados.getConfigurationSection("nomes");
        if (sec != null) for (String id : sec.getKeys(false)) {
            try { copia.put(UUID.fromString(id), sec.getString(id, "")); } catch (IllegalArgumentException ignored) {}
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            copia.put(p.getUniqueId(), p.getName());
            plugin.dados.set("nomes." + p.getUniqueId(), p.getName());
        }
        nomes = Map.copyOf(copia);
        plugin.salvar();
    }
    void aplicar(Player alvo, Player origem) {
        vinculos.compute(alvo.getUniqueId(), (id, old) -> {
            Set<UUID> novo = new HashSet<>(old == null ? Set.of() : old); novo.add(origem.getUniqueId());
            return Set.copyOf(novo);
        });
        plugin.dados.set("compulsoes." + alvo.getUniqueId(), vinculos.get(alvo.getUniqueId()).stream().map(UUID::toString).toList());
        plugin.salvar();
        alvo.sendMessage("§8Um pensamento se desfaz antes que você consiga compreendê-lo…");
    }
    void remover(Player alvo) {
        vinculos.remove(alvo.getUniqueId()); ultimas.remove(alvo.getUniqueId());
        plugin.dados.set("compulsoes." + alvo.getUniqueId(), null); plugin.salvar();
        alvo.sendMessage("§dA névoa em sua mente se dissipa. Suas lembranças estão livres.");
    }
    boolean possui(Player p) { return vinculos.containsKey(p.getUniqueId()); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void chat(AsyncChatEvent e) {
        Set<UUID> origens = vinculos.get(e.getPlayer().getUniqueId());
        if (origens == null) return;
        List<String> associados = origens.stream().map(id -> nomes.getOrDefault(id, "")).toList();
        if (!Regras.bloquear(PlainTextComponentSerializer.plainText().serialize(e.message()), termos, associados, pistas)) return;
        e.setCancelled(true);
        UUID id = e.getPlayer().getUniqueId();
        List<String> opcoes = frases;
        int ultimo = ultimas.getOrDefault(id, -1), n = opcoes.size();
        int escolhido = n <= 1 ? 0 : ThreadLocalRandom.current().nextInt(n - (ultimo >= 0 && ultimo < n ? 1 : 0));
        if (n > 1 && ultimo >= 0 && ultimo < n && escolhido >= ultimo) escolhido++;
        ultimas.put(id, escolhido);
        String frase = n == 0 ? "O que eu tentei escrever?" : opcoes.get(escolhido);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage("§8§o" + frase);
        });
    }
}
