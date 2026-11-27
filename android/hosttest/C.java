import hsh.ou.zz.Board;
public class C { public static void main(String[] a){ Board b=new Board(); System.out.println("red pseudo="+b.genMoves(true).size()); int l=0; for(int m:b.genMoves(true)) if(b.legal(m)) l++; System.out.println("red legal="+l);} }
