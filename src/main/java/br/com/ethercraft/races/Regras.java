package br.com.ethercraft.races;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Locale;

/** Regras puras: nenhum acesso ao Bukkit ou a threads do servidor. */
final class Regras {
    static long dia(long tempo) { return Math.floorDiv(tempo, 24000L); }
    static int fase(long tempo) { return (int) Math.floorMod(dia(tempo), 8L); }
    static boolean noite(long tempo) { long t = Math.floorMod(tempo, 24000L); return t >= 13000 && t < 23000; }
    static boolean cheia(long tempo) { return fase(tempo) == 0; }
    static double pulso(double vida, double max, double piso, double teto, double passo) {
        double baixo = Math.min(piso, max), alto = Math.min(Math.max(teto, baixo), max);
        if (vida < alto) return Math.min(alto, vida + passo);
        return Math.max(baixo, vida - passo);
    }
    private static String base(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").replace('4','a').replace('3','e').replace('0','o')
            .replace('1','i').replace('5','s');
    }
    static String normalizar(String s) { return base(s).replaceAll("[^\\p{L}\\p{N}]", ""); }
    private static boolean nomeCompleto(String texto, String nome) {
        String n = normalizar(nome);
        if (n.isBlank()) return false;
        StringBuilder regex = new StringBuilder("(?<![\\p{L}\\p{N}])");
        for (int i=0;i<n.length();i++) { if (i>0) regex.append("[^\\p{L}\\p{N}]*"); regex.append(java.util.regex.Pattern.quote(n.substring(i,i+1))); }
        regex.append("(?![\\p{L}\\p{N}])");
        return java.util.regex.Pattern.compile(regex.toString()).matcher(base(texto)).find();
    }
    static boolean bloquear(String mensagem, Collection<String> termos, Collection<String> nomes, Collection<String> pistas) {
        String m = normalizar(mensagem);
        if (termos.stream().map(Regras::normalizar).filter(t -> !t.isBlank()).anyMatch(m::contains)) return true;
        return nomes.stream().anyMatch(n -> nomeCompleto(mensagem,n))
            && pistas.stream().map(Regras::normalizar).filter(p -> !p.isBlank()).anyMatch(m::contains);
    }
    private Regras() {}
}
