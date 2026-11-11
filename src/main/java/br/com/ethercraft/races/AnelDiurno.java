package br.com.ethercraft.races;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/** Adaptador opcional: nenhum tipo do Accessory é vinculado ao carregar o EtherRaceSystem. */
final class AnelDiurno {
    private static final String MARCA = "[Ring]";
    private static final String LORE_ANTIGA = "§eEquipe na mão secundária para resistir ao Sol.";
    private final EtherRaceSystem plugin;
    private final NamespacedKey chave;
    private final Map<UUID, CompletableFuture<?>> leituras = new HashMap<>();
    private Plugin accessory;
    private Ponte ponte;
    private boolean avisado;

    AnelDiurno(EtherRaceSystem plugin) {
        this.plugin = plugin;
        chave = new NamespacedKey(plugin, "anel_diurno");
    }

    boolean autentico(ItemStack item) {
        return item != null && item.hasItemMeta()
            && Byte.valueOf((byte) 1).equals(item.getItemMeta().getPersistentDataContainer()
                .get(chave, PersistentDataType.BYTE));
    }

    void marcar(ItemStack item) {
        var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(chave, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        atualizarLore(item);
    }

    private boolean atualizarLore(ItemStack item) {
        if (!autentico(item)) return false;
        var meta = item.getItemMeta();
        var anterior = meta.getLore();
        var lore = anterior == null ? new ArrayList<String>() : new ArrayList<>(anterior);
        lore.removeIf(LORE_ANTIGA::equals);
        if (lore.stream().noneMatch(s -> s.contains(MARCA))) lore.add("§7" + MARCA);
        if (lore.equals(anterior)) return false;
        meta.setLore(lore);
        item.setItemMeta(meta);
        return true;
    }

    void migrarInventario(Player jogador) {
        var inv = jogador.getInventory();
        var itens = inv.getContents();
        for (int i = 0; i < itens.length; i++) {
            if (atualizarLore(itens[i])) inv.setItem(i, itens[i]);
        }
    }

    void esquecer(UUID id) { leituras.remove(id); }

    boolean usaAccessory() {
        return plugin.getServer().getPluginManager().isPluginEnabled("Accessory");
    }

    boolean protege(Player jogador) {
        var atual = plugin.getServer().getPluginManager().getPlugin("Accessory");
        if (atual == null || !atual.isEnabled()) {
            if (accessory != null) { accessory = null; ponte = null; leituras.clear(); }
            for (ItemStack item : jogador.getInventory().getContents()) if (autentico(item)) return true;
            return false;
        }
        try {
            if (atual != accessory) {
                accessory = atual;
                ponte = null;
                avisado = false;
                leituras.clear();
                ponte = new Ponte(atual);
            }
            if (ponte == null) return false;
            var id = jogador.getUniqueId();
            var pendente = leituras.get(id);
            if (pendente != null) {
                if (!pendente.isDone()) return false;
                leituras.remove(id);
                pendente.join(); // Propaga erros sem esperar pela leitura.
            }
            var leitura = ponte.ler(id).toCompletableFuture();
            if (!leitura.isDone()) {
                leituras.put(id, leitura.copy().orTimeout(5, TimeUnit.SECONDS));
                return false;
            }
            var itens = leitura.join();
            return itens instanceof ItemStack[] inventario && ponte.equipado(jogador, inventario);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError erro) {
            if (!avisado) {
                plugin.getLogger().warning("Não foi possível consultar os anéis do Accessory: " + erro);
                avisado = true;
            }
            return false;
        }
    }

    private final class Ponte {
        private final Plugin accessory;
        private final MethodHandle service, read, pages, pageCount, slots, lore, permission, frame, pageSize, start, profiles, available;

        Ponte(Plugin accessory) throws ReflectiveOperationException {
            this.accessory = accessory;
            var tipo = accessory.getClass();
            var loader = tipo.getClassLoader();
            var servico = loader.loadClass("com.blanoir.accessory.api.AccessoryService");
            var pagina = loader.loadClass("com.blanoir.accessory.module.inventory.AccessoryPageManager");
            var perfil = loader.loadClass("com.blanoir.accessory.api.AccessoryProfiles");
            service = metodo(tipo, "service", servico);
            read = metodo(servico, "read", CompletionStage.class, UUID.class);
            pages = metodo(tipo, "pageManager", pagina, Player.class);
            pageCount = metodo(pagina, "pageCount", int.class);
            slots = metodo(pagina, "configuredSlots", List.class, int.class);
            lore = metodo(pagina, "requiredLore", List.class, int.class, int.class);
            permission = metodo(pagina, "requiredPermission", String.class, int.class, int.class);
            frame = metodo(pagina, "frameSlots", List.class, int.class, int.class);
            pageSize = metodo(pagina, "pageSize", int.class, int.class);
            start = metodo(tipo, "accessoryPageStart", int.class, int.class);
            profiles = metodo(tipo, "profiles", perfil);
            available = metodo(perfil, "isSlotAvailable", boolean.class, Player.class, int.class, int.class);
        }

        // Seleciona assinaturas exatas sem resolver métodos de integrações opcionais do Accessory.
        private static MethodHandle metodo(Class<?> dono, String nome, Class<?> retorno, Class<?>... argumentos)
            throws ReflectiveOperationException {
            return MethodHandles.publicLookup().findVirtual(dono, nome, MethodType.methodType(retorno, argumentos));
        }

        private static Object chamar(MethodHandle metodo, Object... argumentos) {
            try {
                return metodo.invokeWithArguments(argumentos);
            } catch (RuntimeException | Error erro) {
                throw erro;
            } catch (Throwable erro) {
                throw new IllegalStateException(erro);
            }
        }

        CompletionStage<?> ler(UUID jogador) throws ReflectiveOperationException {
            return (CompletionStage<?>) chamar(read, chamar(service, accessory), jogador);
        }

        boolean equipado(Player jogador, ItemStack[] itens) throws ReflectiveOperationException {
            var paginas = chamar(pages, accessory, jogador);
            var perfil = chamar(profiles, accessory);
            int total = (int) chamar(pageCount, paginas);
            for (int pagina = 1; pagina <= total; pagina++) {
                int inicio = (int) chamar(start, accessory, pagina);
                int tamanho = (int) chamar(pageSize, paginas, pagina);
                var moldura = (List<?>) chamar(frame, paginas, pagina, tamanho);
                for (var objeto : (List<?>) chamar(slots, paginas, pagina)) {
                    int slot = (int) objeto;
                    int indice = inicio + slot;
                    if (slot < 0 || slot >= tamanho || indice < 0 || indice >= itens.length
                        || !autentico(itens[indice]) || moldura.contains(slot)) continue;
                    if (!((List<?>) chamar(lore, paginas, pagina, slot)).stream()
                        .anyMatch(marca -> MARCA.equalsIgnoreCase(String.valueOf(marca).strip()))) continue;
                    if (!(boolean) chamar(available, perfil, jogador, pagina, slot)) continue;
                    var requisito = (String) chamar(permission, paginas, pagina, slot);
                    if (requisito == null || requisito.isBlank() || jogador.hasPermission(requisito)) return true;
                }
            }
            return false;
        }
    }
}
