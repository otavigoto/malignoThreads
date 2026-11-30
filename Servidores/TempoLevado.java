package Servidores;

public class TempoLevado extends Comunicado
{
    private long tempo;

    public TempoLevado(long tempo) throws Exception
    {
        if (tempo < 0)
            throw new Exception("Tempo invalido");

        this.tempo = tempo;
    }

    public long getTempo()
    {
        return this.tempo;
    }
}