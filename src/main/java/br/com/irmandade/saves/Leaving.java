package br.com.irmandade.saves;

/** Conexão de jogo que já saiu para a fase de configuração e não pode mais receber pacotes de jogo. */
public interface Leaving {
    void saves$markLeft();
}
