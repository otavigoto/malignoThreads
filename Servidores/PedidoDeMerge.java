package Servidores;

public class PedidoDeMerge extends Comunicado
{
    private byte[] vetor;

    public PedidoDeMerge(byte[] vetor) throws Exception
    {
        if (vetor == null)
            throw new Exception("Vetor ausente");

        this.vetor = vetor;
    }

    public byte[] getVetor()
    {
        return this.vetor;
    }
}