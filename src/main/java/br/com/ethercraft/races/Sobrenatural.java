package br.com.ethercraft.races;

import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import java.util.*;

/** Toda mutação de mundo/jogador ocorre exclusivamente na thread principal. */
final class Sobrenatural implements Listener {
    private final EtherRaceSystem plugin;
    private final Memorias memorias;
    private final Map<UUID, Cena> cenas = new HashMap<>();
    private final Map<UUID, Forma> formas = new HashMap<>();
    private final Map<UUID, Estado> estados = new HashMap<>();
    private final Map<UUID, Long> presos = new HashMap<>(), imunes = new HashMap<>(), ocultos = new HashMap<>();
    private final Map<String, Long> recargas = new HashMap<>();
    private final Map<UUID, String> armados = new HashMap<>();
    private final Map<UUID, UUID> modelos = new HashMap<>();
    private final Set<UUID> redirecionando = new HashSet<>();
    private final NamespacedKey modelo, anel, vida;
    private BukkitTask tarefa;
    private long tick;

    private record Cena(String tipo, long fim, boolean debug) {}
    private record Forma(LivingEntity modelo, String tipo, long fim, boolean debug) {}
    private record Efeito(PotionEffect anterior, long expira) {}
    private static final class Estado {
        final boolean voo, voando, invisivel;
        boolean mudouVoo, mudouInvisivel, mudouPose;
        final Map<PotionEffectType, Efeito> efeitos = new HashMap<>();
        final Map<PotionEffectType, Integer> amplificadores = new HashMap<>();
        final Map<PotionEffectType, Long> prazos = new HashMap<>();
        Estado(Player p) { voo = p.getAllowFlight(); voando = p.isFlying(); invisivel = p.isInvisible(); }
    }
    Sobrenatural(EtherRaceSystem plugin) {
        this.plugin = plugin; memorias = new Memorias(plugin);
        modelo = new NamespacedKey(plugin, "modelo"); anel = new NamespacedKey(plugin, "anel_diurno");
        vida = new NamespacedKey(plugin, "vida_lobisomem");
        Bukkit.getPluginManager().registerEvents(memorias, plugin);
    }
    void iniciar() {
        memorias.carregar();
        for (World w : Bukkit.getWorlds()) for (Entity e : w.getEntities()) removerOrfao(e);
        for (Player p : Bukkit.getOnlinePlayers()) recuperar(p);
        tarefa = Bukkit.getScheduler().runTaskTimer(plugin, this::passo, 1L, 1L);
    }
    void encerrar() {
        if (tarefa != null) tarefa.cancel();
        for (Player p : Bukkit.getOnlinePlayers()) limpar(p);
        formas.values().forEach(f -> f.modelo.remove());
        cenas.clear(); formas.clear(); modelos.clear(); presos.clear(); ocultos.clear(); armados.clear();
        plugin.salvar();
    }
    private double numero(String path, double valor) { return plugin.getConfig().getDouble(path, valor); }
    private int inteiro(String path, int valor) { return plugin.getConfig().getInt(path, valor); }
    private boolean tipo(Player p, String tipo) { return plugin.transformacao(p).equals(tipo); }
    private boolean permitido(Player p) {
        return !plugin.getConfig().getStringList("sobrenatural.mundos_desativados").contains(p.getWorld().getName())
            && p.getGameMode() != GameMode.SPECTATOR && !p.isDead();
    }
    private boolean lunar(World w) { return w.getEnvironment() == World.Environment.NORMAL; }
    private double max(Player p) { var a = p.getAttribute(Attribute.MAX_HEALTH); return a == null ? 20 : a.getValue(); }
    private void curar(Player p, double qtd) { if (!p.isDead()) p.setHealth(Math.min(max(p), p.getHealth() + Math.max(0, qtd))); }
    private void msg(Player p, String s) { p.sendMessage("§5" + s); }
    private Estado estado(Player p) {
        return estados.computeIfAbsent(p.getUniqueId(), id -> {
            Estado s = new Estado(p);
            String base = plugin.path(p, "temporario");
            plugin.dados.set(base + ".voo", s.voo); plugin.dados.set(base + ".voando", s.voando);
            plugin.dados.set(base + ".invisivel", s.invisivel); plugin.salvar();
            return s;
        });
    }
    private void efeito(Player p, PotionEffectType tipo, int duracao, int amp) {
        Estado s = estado(p);
        PotionEffect atual = p.getPotionEffect(tipo);
        if (atual != null && atual.getAmplifier() > amp) return;
        if (!s.efeitos.containsKey(tipo)) {
            s.efeitos.put(tipo, new Efeito(atual, atual == null || atual.isInfinite() ? Long.MAX_VALUE : tick + atual.getDuration()));
            String base = plugin.path(p, "temporario.efeitos." + tipo.getKey().getKey());
            plugin.dados.set(base + ".existia", atual != null);
            plugin.dados.set(base + ".nosso_amp", amp);
            if (atual != null) {
                plugin.dados.set(base + ".amp", atual.getAmplifier());
                plugin.dados.set(base + ".expira", atual.isInfinite() ? -1L : System.currentTimeMillis() + atual.getDuration() * 50L);
                plugin.dados.set(base + ".ambient", atual.isAmbient());
                plugin.dados.set(base + ".particles", atual.hasParticles());
                plugin.dados.set(base + ".icon", atual.hasIcon());
            }
            plugin.salvar();
        }
        // Nunca enfraquece uma poção mais forte já existente.
        if (atual == null || atual.getAmplifier() <= amp) {
            p.addPotionEffect(new PotionEffect(tipo, duracao, amp, false, false, true));
            s.amplificadores.put(tipo, amp); s.prazos.put(tipo, tick + duracao);
            plugin.dados.set(plugin.path(p, "temporario.efeitos." + tipo.getKey().getKey() + ".nosso_amp"), amp);
        }
    }
    private void retirarEfeito(Player p, PotionEffectType tipo) {
        Estado s = estados.get(p.getUniqueId());
        if (s == null) return;
        Efeito e = s.efeitos.remove(tipo);
        if (e == null) return;
        PotionEffect atual = p.getPotionEffect(tipo);
        Integer nossoAmp = s.amplificadores.remove(tipo);
        long prazo = s.prazos.getOrDefault(tipo, 0L); s.prazos.remove(tipo);
        boolean nosso = atual == null || (nossoAmp != null && atual.getAmplifier() == nossoAmp && !atual.isInfinite() && atual.getDuration() <= Math.max(0, prazo - tick) + 2);
        if (!nosso) { plugin.dados.set(plugin.path(p, "temporario.efeitos." + tipo.getKey().getKey()), null); return; }
        p.removePotionEffect(tipo);
        if (e.anterior != null && e.expira > tick) {
            int dur = e.anterior.isInfinite() ? PotionEffect.INFINITE_DURATION : (int)Math.min(Integer.MAX_VALUE, e.expira - tick);
            p.addPotionEffect(new PotionEffect(tipo, dur, e.anterior.getAmplifier(), e.anterior.isAmbient(), e.anterior.hasParticles(), e.anterior.hasIcon()));
        }
        plugin.dados.set(plugin.path(p, "temporario.efeitos." + tipo.getKey().getKey()), null);
    }
    private void recuperar(Player p) {
        String base = plugin.path(p, "temporario");
        if (plugin.dados.isConfigurationSection(base)) {
            if (plugin.dados.getBoolean(base + ".mudou_invisivel")) p.setInvisible(plugin.dados.getBoolean(base + ".invisivel"));
            if (plugin.dados.getBoolean(base + ".mudou_voo") && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)) {
                p.setAllowFlight(plugin.dados.getBoolean(base + ".voo"));
                if (p.getAllowFlight()) p.setFlying(plugin.dados.getBoolean(base + ".voando"));
            }
            var efeitos = plugin.dados.getConfigurationSection(base + ".efeitos");
            if (efeitos != null) for (String id : efeitos.getKeys(false)) {
                PotionEffectType t = Registry.EFFECT.get(NamespacedKey.minecraft(id));
                if (t == null) continue;
                PotionEffect atual = p.getPotionEffect(t);
                if (atual != null && (atual.isInfinite() || atual.getAmplifier() != efeitos.getInt(id + ".nosso_amp", -999))) continue;
                p.removePotionEffect(t);
                if (!efeitos.getBoolean(id + ".existia")) continue;
                long exp = efeitos.getLong(id + ".expira");
                int dur = exp == -1 ? -1 : (int)Math.min(Integer.MAX_VALUE, Math.max(0, (exp-System.currentTimeMillis())/50));
                if (dur != 0) p.addPotionEffect(new PotionEffect(t, dur, efeitos.getInt(id + ".amp"),
                    efeitos.getBoolean(id + ".ambient"), efeitos.getBoolean(id + ".particles"), efeitos.getBoolean(id + ".icon")));
            }
            if (plugin.dados.getBoolean(base + ".mudou_pose")) { p.setSwimming(false); p.setPose(Pose.STANDING, false); }
            plugin.dados.set(base, null); plugin.salvar();
        }
        removerVida(p);
    }
    void limpar(Player p) {
        UUID id = p.getUniqueId();
        cenas.remove(id); presos.remove(id); ocultos.remove(id); armados.remove(id);
        removerForma(p);
        Estado s = estados.get(id);
        if (s != null) {
            for (PotionEffectType t : new ArrayList<>(s.efeitos.keySet())) retirarEfeito(p, t);
            if (s.mudouInvisivel) p.setInvisible(s.invisivel);
            if (s.mudouVoo && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)) {
                p.setAllowFlight(s.voo); if (s.voo) p.setFlying(s.voando);
            }
            if (s.mudouPose) { p.setSwimming(false); p.setPose(Pose.STANDING, false); }
            estados.remove(id);
            plugin.dados.set(plugin.path(p, "temporario"), null); plugin.salvar();
        }
        removerVida(p);
        for (Player outro : Bukkit.getOnlinePlayers()) outro.showPlayer(plugin, p);
    }
    private void removerVida(Player p) {
        var a = p.getAttribute(Attribute.MAX_HEALTH);
        if (a != null) for (var m : new ArrayList<>(a.getModifiers())) if (m.getKey().equals(vida)) a.removeModifier(m);
        if (!p.isDead() && p.getHealth() > max(p)) p.setHealth(max(p));
    }
    void adquirir(Player p, String tipo) {
        if (tipo.equals("vampiro")) {
            plugin.dados.set(plugin.path(p, "iniciacao_pendente"), true); plugin.salvar();
            iniciarCena(p, "vampiro", false);
        } else msg(p, "A licantropia corre em suas veias. Observe os sinais da próxima lua cheia.");
    }
    private void iniciarCena(Player p, String tipo, boolean debug) {
        if (cenas.containsKey(p.getUniqueId()) || p.isDead()) return;
        limpar(p); estado(p).mudouPose = true;
        plugin.dados.set(plugin.path(p,"temporario.mudou_pose"),true); plugin.salvar();
        if (p.isInsideVehicle()) p.leaveVehicle();
        int segundos = Math.max(2, inteiro("transformacao.duracao_segundos", 10));
        cenas.put(p.getUniqueId(), new Cena(tipo, tick + segundos * 20L, debug));
        p.setSwimming(true); p.setPose(Pose.SWIMMING, true);
        msg(p, tipo.equals("vampiro") ? "Seu coração perde o ritmo… suas forças estão desaparecendo."
            : "A lua cheia chegou. Seus ossos se retorcem… a transformação começou!");
    }
    private void passo() {
        tick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (!permitido(p)) { if (estados.containsKey(id)) limpar(p); continue; }
            Cena cena = cenas.get(id);
            if (cena != null) {
                p.setSwimming(true); p.setPose(Pose.SWIMMING, true); p.setVelocity(new Vector());
                if (tick % 20 == 0) dor(p, cena);
                if (tick >= cena.fim) concluirCena(p, cena);
                continue;
            }
            Forma f = formas.get(id);
            if (f != null) {
                if (!f.modelo.isValid() || f.modelo.getWorld() != p.getWorld()) { limpar(p); continue; }
                f.modelo.teleport(p.getLocation());
                if (tick >= f.fim || (f.tipo.equals("lobo") && !f.debug && (!lunar(p.getWorld()) || !Regras.noite(p.getWorld().getFullTime()) || !Regras.cheia(p.getWorld().getFullTime())))) {
                    boolean bat = f.tipo.equals("morcego"); limpar(p);
                    if (bat && !p.isOnGround()) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 120, 0));
                    msg(p, bat ? "Você retorna à sua forma habitual." : "O amanhecer acalma a fera. Seu corpo volta ao normal.");
                    continue;
                }
            }
            if (tick % 10 != 0) continue;
            if (presos.getOrDefault(id, 0L) <= tick) presos.remove(id);
            if (ocultos.containsKey(id) && ocultos.get(id) <= tick) revelar(p);
            if (tipo(p,"lobisomem")) lua(p);
            if (tipo(p,"vampiro")) vampiro(p);
            f = formas.get(id);
            if (f != null && f.tipo.equals("lobo")) {
                efeito(p, PotionEffectType.SPEED, 30, inteiro("lobisomem.velocidade", 1));
                efeito(p, PotionEffectType.STRENGTH, 30, inteiro("lobisomem.forca", 0));
                efeito(p, PotionEffectType.JUMP_BOOST, 30, inteiro("lobisomem.pulo", 1));
            }
        }
    }
    private void dor(Player p, Cena cena) {
        double piso = numero("transformacao.vida_minima", 6), teto = numero("transformacao.vida_regenerada", 8);
        if (p.getHealth() > teto) {
            p.setHealth(Math.max(teto, p.getHealth() - numero("transformacao.dano_por_pulso", 2)));
        } else {
            double antes = p.getHealth();
            p.setHealth(Regras.pulso(antes, max(p), piso, teto, numero("transformacao.passo_ciclo", 2)));
        }
        p.playHurtAnimation(p.getYaw());
        efeito(p, PotionEffectType.NAUSEA, 60, 0);
        // Wither fornece os corações negros; seu dano vanilla é cancelado no evento abaixo.
        if (cena.tipo.equals("vampiro")) efeito(p, PotionEffectType.WITHER, 60, 0);
    }
    private void concluirCena(Player p, Cena c) {
        limpar(p);
        if (c.tipo.equals("lobisomem")) {
            if (!c.debug) {
                plugin.dados.set(plugin.path(p, "ultima_lua"), chaveNoite(p)); plugin.salvar();
            }
            forma(p, "lobo", c.debug ? tick + 1200 : Long.MAX_VALUE, c.debug);
            var a = p.getAttribute(Attribute.MAX_HEALTH);
            if (a != null) a.addTransientModifier(new AttributeModifier(vida, numero("lobisomem.vida_extra", 10), AttributeModifier.Operation.ADD_NUMBER));
            curar(p, numero("lobisomem.vida_extra", 10));
            msg(p, "A dor cessa. A fera desperta, forte e faminta!");
        } else {
            if (!c.debug) { plugin.dados.set(plugin.path(p, "iniciacao_pendente"), null); plugin.salvar(); }
            msg(p, "Seu coração silencia. Uma sede desconhecida desperta em você…");
        }
    }
    private String chaveNoite(Player p) { return p.getWorld().getUID() + ":" + Regras.dia(p.getWorld().getFullTime()); }
    private void lua(Player p) {
        World w = p.getWorld(); long tempo = w.getFullTime();
        if (!lunar(w) || !Regras.cheia(tempo)) return;
        if (Regras.noite(tempo)) {
            if (formas.containsKey(p.getUniqueId())) return;
            // Ao reconectar na mesma noite, a cena já concluída não é repetida.
            if (chaveNoite(p).equals(plugin.dados.getString(plugin.path(p,"ultima_lua")))) {
                forma(p,"lobo",Long.MAX_VALUE,false);
                var a = p.getAttribute(Attribute.MAX_HEALTH);
                if (a != null) a.addTransientModifier(new AttributeModifier(vida, numero("lobisomem.vida_extra",10), AttributeModifier.Operation.ADD_NUMBER));
            } else iniciarCena(p, "lobisomem", false);
            return;
        }
        long hora = Math.floorMod(tempo, 24000L);
        if (hora >= 13000) return;
        int etapa = hora >= 11000 ? 2 : hora >= 6000 ? 1 : 0;
        String chave = chaveNoite(p) + ":" + etapa;
        if (chave.equals(plugin.dados.getString(plugin.path(p,"aviso_lua")))) return;
        plugin.dados.set(plugin.path(p,"aviso_lua"), chave); plugin.salvar();
        String[] frases = {"Você sente algo mudando em seu corpo…", "Seus músculos se contraem. Algo dentro de você está despertando.", "Você sente a Lua se aproximando… procure um lugar seguro."};
        msg(p, frases[etapa]);
        // Avisos curam antes da pontada quando a vida está baixa. Nunca abaixo de 3 corações.
        if (p.getHealth() < 8) curar(p, 8 - p.getHealth());
        p.setHealth(Math.max(Math.min(6,max(p)), p.getHealth() - Math.max(0,numero("lobisomem.dano_aviso",1))));
        p.playHurtAnimation(p.getYaw());
    }
    private void forma(Player p, String tipo, long fim, boolean debug) {
        removerForma(p); estado(p);
        LivingEntity entidade;
        if (tipo.equals("lobo")) {
            entidade = p.getWorld().spawn(p.getLocation(), Wolf.class, w -> {
                w.setAdult(); w.setAI(false); w.setSilent(true); w.setCollidable(false);
                w.setGravity(false); w.setPersistent(false); w.setRemoveWhenFarAway(true);
                w.getPersistentDataContainer().set(modelo, PersistentDataType.STRING, p.getUniqueId().toString());
                var a = w.getAttribute(Attribute.SCALE); if (a != null) a.setBaseValue(Math.max(.1, Math.min(8,numero("lobisomem.escala_lobo",1.6))));
            });
        } else {
            entidade = p.getWorld().spawn(p.getLocation(), Bat.class, b -> {
                b.setAI(false); b.setAwake(true); b.setSilent(true); b.setGravity(false); b.setCollidable(false); b.setPersistent(false);
                b.getPersistentDataContainer().set(modelo, PersistentDataType.STRING, p.getUniqueId().toString());
            });
            estado(p).mudouVoo = true;
            plugin.dados.set(plugin.path(p,"temporario.mudou_voo"),true); plugin.salvar();
            p.setAllowFlight(true); p.setFlying(true);
        }
        formas.put(p.getUniqueId(), new Forma(entidade, tipo, fim, debug));
        modelos.put(entidade.getUniqueId(), p.getUniqueId()); ocultar(p);
    }
    private void removerForma(Player p) {
        Forma f = formas.remove(p.getUniqueId());
        if (f != null) { modelos.remove(f.modelo.getUniqueId()); f.modelo.remove(); }
    }
    private void ocultar(Player p) {
        estado(p).mudouInvisivel = true;
        plugin.dados.set(plugin.path(p,"temporario.mudou_invisivel"),true); plugin.salvar();
        p.setInvisible(true);
        for (Player outro : Bukkit.getOnlinePlayers()) if (!outro.equals(p)) outro.hidePlayer(plugin, p);
    }
    private void revelar(Player p) {
        ocultos.remove(p.getUniqueId());
        if (formas.containsKey(p.getUniqueId())) return;
        Estado s = estados.get(p.getUniqueId()); if (s != null) p.setInvisible(s.invisivel);
        for (Player outro : Bukkit.getOnlinePlayers()) outro.showPlayer(plugin,p);
    }
    private boolean temAnel(Player p) {
        ItemStack item = p.getInventory().getItemInOffHand();
        return item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(anel, PersistentDataType.BYTE);
    }
    private boolean sol(Player p) {
        World w = p.getWorld(); long t = Math.floorMod(w.getFullTime(),24000L);
        return lunar(w) && t < 12300 && !w.hasStorm() && p.getEyeLocation().getBlock().getLightFromSky() == 15
            && w.getHighestBlockYAt(p.getLocation()) < p.getEyeLocation().getBlockY();
    }
    private void vampiro(Player p) {
        if (plugin.dados.getBoolean(plugin.path(p,"iniciacao_pendente"))) { iniciarCena(p,"vampiro",false); return; }
        if (p.getFoodLevel() <= inteiro("vampiro.fome_critica",6)) {
            efeito(p,PotionEffectType.WITHER,30,0);
            if (tick % 400 == 0) msg(p,"Sua garganta queima. Você precisa de sangue…");
        } else retirarEfeito(p,PotionEffectType.WITHER);
        if (Regras.noite(p.getWorld().getFullTime()) && lunar(p.getWorld())) {
            efeito(p,PotionEffectType.SPEED,30,0); efeito(p,PotionEffectType.NIGHT_VISION,240,0); efeito(p,PotionEffectType.JUMP_BOOST,30,0);
        } else {
            retirarEfeito(p,PotionEffectType.SPEED); retirarEfeito(p,PotionEffectType.NIGHT_VISION); retirarEfeito(p,PotionEffectType.JUMP_BOOST);
        }
        if (tick % 40 == 0 && sol(p) && !temAnel(p)) {
            if (tick % 120 == 0) msg(p,"O Sol queima sua pele! Procure sombra ou equipe seu anel diurno.");
            p.damage(Math.max(0,numero("vampiro.dano_sol",2)));
        }
        Forma f = formas.get(p.getUniqueId());
        if (f != null && f.tipo.equals("morcego") && tick % 40 == 0) {
            p.setFoodLevel(Math.max(0,p.getFoodLevel()-1));
            if (p.getFoodLevel() <= inteiro("vampiro.fome_critica",6)) {
                limpar(p); p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,120,0));
                msg(p,"Sua sede interrompe a forma de morcego.");
            }
        }
    }
    private boolean pronta(Player p, String poder) {
        long fim = plugin.dados.getLong(plugin.path(p,"recargas." + poder));
        if (fim > System.currentTimeMillis()) {
            msg(p,"Aguarde " + ((fim-System.currentTimeMillis()+999)/1000) + " segundos para usar " + poder + "."); return false;
        }
        return true;
    }
    private void recarga(Player p, String poder, int segundos) {
        plugin.dados.set(plugin.path(p,"recargas."+poder), System.currentTimeMillis()+Math.max(1,segundos)*1000L); plugin.salvar();
    }
    private boolean morcego(Player p) { Forma f = formas.get(p.getUniqueId()); return f != null && f.tipo.equals("morcego"); }
    boolean bloqueado(Player p) { return imovel(p) || morcego(p); }
    private boolean imovel(Player p) { return cenas.containsKey(p.getUniqueId()) || presos.getOrDefault(p.getUniqueId(),0L)>tick; }
    private boolean vivoComSangue(LivingEntity e) {
        return e instanceof Player || e instanceof Animals;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void prepararMordida(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        if (imovel(p) || morcego(p)) { e.setCancelled(true); return; }
        if (tipo(p,"vampiro") && p.getInventory().getItemInMainHand().getType().isAir() && e.getEntity() instanceof LivingEntity alvo
            && vivoComSangue(alvo) && !modelos.containsKey(alvo.getUniqueId())) {
            e.setDamage(e.getDamage()*Math.max(1,numero("vampiro.multiplicador_mordida",4)));
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void mordida(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !tipo(p,"vampiro") || imovel(p) || morcego(p)
            || !p.getInventory().getItemInMainHand().getType().isAir() || e.getFinalDamage()<=0
            || !(e.getEntity() instanceof LivingEntity alvo) || !vivoComSangue(alvo) || modelos.containsKey(alvo.getUniqueId())) return;
        double vidaAntes = alvo.getHealth(), dano = e.getFinalDamage();
        String armado = armados.get(p.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || !tipo(p,"vampiro") || !permitido(p) || imovel(p) || morcego(p)) return;
            double perda = Math.min(dano,Math.max(0,vidaAntes-alvo.getHealth()));
            if (perda<=0) return; // Escudos, absorção e plugins não concedem sangue sem perda de vida.
            String chave = p.getUniqueId()+":mordida";
            if (recargas.getOrDefault(chave,0L)<=tick) {
                recargas.put(chave,tick+Math.max(1,inteiro("vampiro.intervalo_mordida_segundos",3))*20L);
                int alimento = alvo instanceof Player ? inteiro("vampiro.sangue_jogador",8) : inteiro("vampiro.sangue_animal",3);
                p.setFoodLevel(Math.min(20,p.getFoodLevel()+Math.max(0,alimento)));
                p.setSaturation(Math.min(p.getFoodLevel(),p.getSaturation()+Math.max(0,alimento)/2f));
                curar(p,Math.min(perda,numero("vampiro.cura_mordida",4)));
                if (p.getFoodLevel()>inteiro("vampiro.fome_critica",6)) retirarEfeito(p,PotionEffectType.WITHER);
            }
            if (!(alvo instanceof Player vitima) || vitima.isDead() || !vitima.isOnline() || !p.getWorld().getPVP()) return;
            if (armado == null || !Objects.equals(armados.get(p.getUniqueId()),armado)) return;
            armados.remove(p.getUniqueId());
            if (!pronta(p,armado)) return;
            if (armado.equals("compulsao")) {
                if (tipo(vitima,"vampiro")) { msg(p,"A mente deste Vampiro resiste à compulsão."); return; }
                memorias.aplicar(vitima,p); recarga(p,armado,inteiro("compulsao.recarga_segundos",600));
                msg(p,"Você envolveu as lembranças de " + vitima.getName() + " em uma névoa.");
            } else {
                if (imunes.getOrDefault(vitima.getUniqueId(),0L)>tick || imovel(vitima)) { msg(p,"Essa vítima ainda resiste a uma nova captura."); return; }
                if (vitima.isInsideVehicle()) vitima.leaveVehicle();
                presos.put(vitima.getUniqueId(),tick+Math.max(1,inteiro("predacao.imobilidade_segundos",3))*20L);
                imunes.put(vitima.getUniqueId(),tick+Math.max(10,inteiro("predacao.imunidade_segundos",30))*20L);
                // A cegueira é curta e nunca remove uma poção mais forte.
                efeito(vitima,PotionEffectType.BLINDNESS,Math.max(1,inteiro("predacao.cegueira_segundos",5))*20,0);
                ocultos.put(p.getUniqueId(),tick+Math.max(1,inteiro("predacao.ocultacao_segundos",6))*20L); ocultar(p);
                msg(vitima,"Uma presença prende seu corpo… você sente uma dor aguda no pescoço.");
                recarga(p,armado,inteiro("predacao.recarga_segundos",60));
            }
        });
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void danoModelo(EntityDamageEvent e) {
        UUID dono = modelos.get(e.getEntity().getUniqueId());
        if (dono != null) {
            e.setCancelled(true); Player p = Bukkit.getPlayer(dono);
            if (p != null && e instanceof EntityDamageByEntityEvent ataque && !redirecionando.contains(dono)) {
                if (ataque.getDamager().equals(p)) return;
                redirecionando.add(dono);
                try { p.damage(e.getDamage(),ataque.getDamager()); } finally { redirecionando.remove(dono); }
            }
            return;
        }
        if (e.getEntity() instanceof Player p && e.getCause()==EntityDamageEvent.DamageCause.WITHER
            && (cenas.containsKey(p.getUniqueId()) || (tipo(p,"vampiro") && estados.containsKey(p.getUniqueId())
            && Objects.equals(estados.get(p.getUniqueId()).amplificadores.get(PotionEffectType.WITHER), p.getPotionEffect(PotionEffectType.WITHER) == null ? null : p.getPotionEffect(PotionEffectType.WITHER).getAmplifier())))) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void ferido(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getFinalDamage()<=0) return;
        if (presos.remove(p.getUniqueId()) != null) msg(p,"O golpe rompe a paralisia. Você consegue se mover!");
        if (morcego(p)) Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || !morcego(p)) return;
            limpar(p); if (!p.isDead()) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,120,0));
        });
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void mover(PlayerMoveEvent e) {
        if (e instanceof PlayerTeleportEvent || !imovel(e.getPlayer()) || e.getTo()==null) return;
        if (e.hasChangedPosition()) {
            Location l = e.getFrom().clone(); l.setYaw(e.getTo().getYaw()); l.setPitch(e.getTo().getPitch()); e.setTo(l);
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void teleportar(PlayerTeleportEvent e) { limpar(e.getPlayer()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void modo(PlayerGameModeChangeEvent e) { limpar(e.getPlayer()); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void veiculo(VehicleEnterEvent e) { if (e.getEntered() instanceof Player p && (imovel(p)||formas.containsKey(p.getUniqueId()))) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void interagir(PlayerInteractEvent e) {
        if (imovel(e.getPlayer()) || morcego(e.getPlayer())) { e.setCancelled(true); return; }
        if (e.getHand()==EquipmentSlot.HAND && e.getPlayer().isSneaking() && e.getAction().isRightClick()
            && e.getPlayer().getInventory().getItemInMainHand().getType().isAir() && tipo(e.getPlayer(),"vampiro")) {
            e.setCancelled(true); poder(e.getPlayer(),"morcego");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void entidade(PlayerInteractEntityEvent e) {
        if (imovel(e.getPlayer()) || morcego(e.getPlayer()) || modelos.containsKey(e.getRightClicked().getUniqueId())) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void quebrar(org.bukkit.event.block.BlockBreakEvent e) { if(imovel(e.getPlayer())||morcego(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void colocar(org.bukkit.event.block.BlockPlaceEvent e) { if(imovel(e.getPlayer())||morcego(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void consumir(PlayerItemConsumeEvent e) { if(imovel(e.getPlayer())||morcego(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void comida(PlayerItemConsumeEvent e) {
        Player p=e.getPlayer(); if (!tipo(p,"vampiro")) return;
        String nome=e.getItem().getType().name(); if (!e.getItem().getType().isEdible()) return;
        // Sangue vivo é superior à carne crua; os demais alimentos não sustentam o Vampiro.
        Set<String> cruas=Set.of("BEEF","PORKCHOP","CHICKEN","MUTTON","RABBIT","COD","SALMON");
        int antes=p.getFoodLevel();
        Bukkit.getScheduler().runTask(plugin,()->{
            if (!p.isOnline()||!tipo(p,"vampiro")||p.isDead()) return;
            if(cruas.contains(nome)) { p.setFoodLevel(Math.min(20,antes+inteiro("vampiro.alimento_carne_crua",2))); p.setSaturation(Math.min(p.getSaturation(),2)); }
            else { p.setFoodLevel(Math.min(20,antes+1)); p.setSaturation(0); efeito(p,PotionEffectType.HUNGER,inteiro("vampiro.fome_comida_segundos",20)*20,0); msg(p,"Esse alimento não sacia sua sede de sangue."); }
        });
    }
    @EventHandler public void entrar(PlayerJoinEvent e) {
        Player p=e.getPlayer(); recuperar(p); memorias.atualizarNomes();
        for(Player outro:Bukkit.getOnlinePlayers()) if (!outro.equals(p) && (formas.containsKey(outro.getUniqueId())||ocultos.containsKey(outro.getUniqueId()))) p.hidePlayer(plugin,outro);
    }
    @EventHandler public void sair(PlayerQuitEvent e) { limpar(e.getPlayer()); }
    @EventHandler public void morrer(PlayerDeathEvent e) { limpar(e.getEntity()); }
    @EventHandler public void mundo(PlayerChangedWorldEvent e) { limpar(e.getPlayer()); }
    @EventHandler public void chunk(org.bukkit.event.world.ChunkLoadEvent e) { for(Entity ent:e.getChunk().getEntities()) removerOrfao(ent); }
    private void removerOrfao(Entity e) {
        if(e.getPersistentDataContainer().has(modelo,PersistentDataType.STRING) && !modelos.containsKey(e.getUniqueId())) e.remove();
    }
    private void poder(Player p,String acao) {
        if(!tipo(p,"vampiro")) { msg(p,"Somente Vampiros podem usar esse poder."); return; }
        if(!permitido(p)||imovel(p)) { msg(p,"Você não consegue usar esse poder agora."); return; }
        if(acao.equals("morcego") && morcego(p)) {
            limpar(p); if(!p.isOnGround()) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,120,0)); return;
        }
        if(morcego(p)) { msg(p,"Retorne à sua forma habitual primeiro."); return; }
        if(!Set.of("morcego","predacao","compulsao").contains(acao)) { msg(p,"Poderes: morcego, predacao, compulsao."); return; }
        if(!pronta(p,acao)) return;
        if(acao.equals("morcego")) {
            if(p.getFoodLevel()<=inteiro("vampiro.fome_critica",6)) { msg(p,"Você precisa beber sangue antes de voar."); return; }
            if(p.isInsideVehicle()) p.leaveVehicle();
            forma(p,"morcego",tick+Math.max(1,inteiro("morcego.duracao_segundos",30))*20L,false);
            recarga(p,acao,inteiro("morcego.recarga_segundos",60));
        } else {
            armados.put(p.getUniqueId(),acao);
            msg(p,"Poder preparado: "+acao+". Acerte uma mordida com a mão vazia para ativá-lo. Use /raca poder cancelar para desistir.");
        }
    }
    boolean comando(CommandSender sender,String[] args) {
        if(args.length==0) return false;
        if(args[0].equalsIgnoreCase("poder")) {
            if(!(sender instanceof Player p)) { sender.sendMessage("Somente jogadores."); return true; }
            String a=args.length>1?args[1].toLowerCase(Locale.ROOT):"";
            if(a.equals("cancelar")) { armados.remove(p.getUniqueId()); msg(p,"Poder cancelado."); }
            else poder(p,a); return true;
        }
        if(args[0].equalsIgnoreCase("ritual")) { ritual(sender,args); return true; }
        if(!args[0].equalsIgnoreCase("debug")||args.length<2) return false;
        String a=args[1].toLowerCase(Locale.ROOT);
        if(!Set.of("lua","lobisomem","vampiro","encerrar").contains(a)) return false;
        if(!sender.hasPermission("etherracesystem.admin")) { sender.sendMessage("§cSem permissão."); return true; }
        Player p=args.length>2?Bukkit.getPlayerExact(args[2]):sender instanceof Player pl?pl:null;
        if(p==null) { sender.sendMessage("§cInforme um jogador online."); return true; }
        switch(a) {
            case "lua" -> sender.sendMessage("§eMundo: "+p.getWorld().getName()+" | fase: "+Regras.fase(p.getWorld().getFullTime())+" (0=cheia) | noite: "+Regras.noite(p.getWorld().getFullTime()));
            case "lobisomem","vampiro" -> iniciarCena(p,a,true);
            case "encerrar" -> { limpar(p); sender.sendMessage("§aCena e forma encerradas. A condição salva foi preservada."); }
        }
        return true;
    }
    private void ritual(CommandSender sender,String[] args) {
        if(!sender.hasPermission("etherracesystem.magia")) { sender.sendMessage("§cEsse ritual exige uma bruxa ou um mago."); return; }
        if(args.length<3) { sender.sendMessage("§e/raca ritual <anel|memoria> <jogador>"); return; }
        Player alvo=Bukkit.getPlayerExact(args[2]);
        if(alvo==null) { sender.sendMessage("§cJogador não encontrado."); return; }
        if(sender instanceof Player bruxa && (!bruxa.getWorld().equals(alvo.getWorld())||bruxa.getLocation().distanceSquared(alvo.getLocation())>25)) {
            sender.sendMessage("§cAproxime-se a até 5 blocos do alvo."); return;
        }
        String ritual=args[1].toLowerCase(Locale.ROOT);
        if(!Set.of("anel","memoria").contains(ritual)) { sender.sendMessage("§cUse anel ou memoria."); return; }
        if(ritual.equals("memoria")&&!memorias.possui(alvo)) { sender.sendMessage("§eEsse jogador não possui compulsão."); return; }
        if(ritual.equals("anel")&&alvo.getInventory().firstEmpty()==-1) { sender.sendMessage("§cO alvo precisa liberar espaço no inventário."); return; }
        if(sender instanceof Player bruxa && !pagar(bruxa,ritual)) return;
        if(ritual.equals("memoria")) memorias.remover(alvo);
        else {
            ItemStack item=new ItemStack(Material.GOLD_NUGGET); var meta=item.getItemMeta();
            meta.setDisplayName("§bAnel Diurno"); meta.setLore(List.of("§7Encantado por uma bruxa ou mago.","§eEquipe na mão secundária para resistir ao Sol."));
            meta.setCustomModelData(inteiro("rituais.anel.custom_model_data",263003));
            meta.getPersistentDataContainer().set(anel,PersistentDataType.BYTE,(byte)1); item.setItemMeta(meta);
            alvo.getInventory().addItem(item);
            msg(alvo,"Você recebeu um Anel Diurno. Equipe-o na mão secundária para caminhar ao Sol.");
        }
        sender.sendMessage("§aRitual concluído.");
    }
    private boolean pagar(Player p,String ritual) {
        var sec=plugin.getConfig().getConfigurationSection("rituais."+ritual+".ingredientes");
        if(sec==null) { msg(p,"Receita do ritual indisponível. Avise a administração."); return false; }
        List<ItemStack> custo=new ArrayList<>();
        for(String id:sec.getKeys(false)) {
            Material m=Material.matchMaterial(id); int n=sec.getInt(id);
            if(m==null||n<=0) { msg(p,"Receita inválida: "+id); return false; }
            // Ingredientes comuns exatos: relíquias com PDC não são consumidas como material.
            ItemStack it=new ItemStack(m,n);
            if(!p.getInventory().containsAtLeast(it,n)) { msg(p,"O ritual exige "+n+" × "+m.name()+"."); return false; }
            custo.add(it);
        }
        for(ItemStack item:custo) p.getInventory().removeItem(item);
        return true;
    }
}
