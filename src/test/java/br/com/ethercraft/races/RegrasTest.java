package br.com.ethercraft.races;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class RegrasTest {
    @Test void cicloLunarEMargensDaNoite() {
        assertTrue(Regras.cheia(0)); assertTrue(Regras.cheia(8*24000)); assertFalse(Regras.cheia(24000));
        assertFalse(Regras.noite(12999)); assertTrue(Regras.noite(13000));
        assertTrue(Regras.noite(22999)); assertFalse(Regras.noite(23000));
        assertEquals(7,Regras.fase(-1)); assertEquals(7,Regras.fase(7*24000));
    }
    @Test void cicloDeDorNaoMataERecuperaVidaBaixa() {
        assertEquals(8,Regras.pulso(6,20,6,8,2));
        assertEquals(6,Regras.pulso(8,20,6,8,2));
        assertEquals(3,Regras.pulso(1,20,6,8,2));
        for(double max:new double[]{1,4,6,20,40}) {
            double vida=Math.min(1,max);
            for(int i=0;i<100;i++) { vida=Regras.pulso(vida,max,6,8,2); assertTrue(vida>0&&vida<=max); }
        }
    }
    @Test void compulsaoReconheceVariantesEReferenciaAoNome() {
        var termos=List.of("vampir","dracula"); var nomes=List.of("MrSerluiz"); var pistas=List.of("mordeu","morcego");
        assertTrue(Regras.bloquear("VÁMPIROS",termos,nomes,pistas));
        assertTrue(Regras.bloquear("v.4.m.p.1.r.0",termos,nomes,pistas));
        assertTrue(Regras.bloquear("MrSerluiz me mordeu!",termos,nomes,pistas));
        assertTrue(Regras.bloquear("O morcego era o MrSerluiz",termos,nomes,pistas));
        assertFalse(Regras.bloquear("MrSerluiz comprou madeira",termos,nomes,pistas));
        assertFalse(Regras.bloquear("Vi um morcego na caverna",termos,nomes,pistas));
        assertFalse(Regras.bloquear("Preciso de sangue para o ritual",termos,nomes,pistas));
        assertFalse(Regras.bloquear("A banana caiu perto do morcego",termos,List.of("Ana"),pistas));
        assertTrue(Regras.bloquear("A Ana virou morcego",termos,List.of("Ana"),pistas));
        assertFalse(Regras.bloquear("oi",List.of(""),List.of(""),List.of("")));
    }
}
