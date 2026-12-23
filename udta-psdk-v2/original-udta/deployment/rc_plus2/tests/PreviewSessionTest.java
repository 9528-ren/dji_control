package org.udta.fieldvision;

public final class PreviewSessionTest {
    public static void main(String[] args) {
        PreviewSession session = new PreviewSession();
        for (int run=0; run<10; run++) {
            long first = session.attach();
            check(session.size()==null && !session.update(first,0,1080));
            check(session.retry(first,true)==0);
            long second = session.retry(first,false);
            check(second!=0 && session.retry(second,false)==0);
            check(!session.update(first,1440,1080) && session.size()==null);
            check(session.update(second,1440,1080) && session.size()[1]==1080);
            session.detach();
            check(!session.update(second,640,480) && session.size()==null);
            long third = session.attach();
            check(session.retry(second,false)==0);
            check(session.update(third,1920,1080) && session.retry(third,false)==0);
            session.detach();
        }
        System.out.println("PreviewSessionTest passed");
    }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
}
