package org.udta.fieldvision;

/** Main-thread, one-shot acquisition. Never chooses by position in a list. */
final class AutoLock {
    static final class Hit {
        final String kind;
        final int id;
        final double score,l,t,r,b;
        Hit(String kind,int id,double score,double l,double t,double r,double b) {
            this.kind=kind; this.id=id; this.score=score; this.l=l; this.t=t; this.r=r; this.b=b;
        }
        boolean valid() {
            return id>=0 && score>=.55 && score<=1 && 0<=l && l<r && r<=1 && 0<=t && t<b && b<=1;
        }
        boolean same(Hit h) {
            boolean sameClass = kind.equals(h.kind);
            if (!sameClass && !(ImageFollow.vehicle(kind) && ImageFollow.vehicle(h.kind))) return false;
            double overlap = Math.max(0, Math.min(r,h.r)-Math.max(l,h.l))
                           * Math.max(0, Math.min(b,h.b)-Math.max(t,h.t));
            double threshold = sameClass ? .30 : .60;
            return overlap >= threshold * ((r-l)*(b-t) + (h.r-h.l)*(h.b-h.t) - overlap);
        }
    }

    final boolean vehicle;
    final long deadline;
    private long last=-1,at=-1;
    private String board="";
    private Hit previous;
    private int hits;
    boolean ambiguous;
    AutoLock(boolean vehicle,long now) { this.vehicle=vehicle; deadline=now+10000; }

    Hit accept(long now,String session,long seq,double age,Iterable<Hit> objects) {
        if(now>=deadline || session.isEmpty() || seq<0 || !(age>=0 && age<400)) {
            previous=null; hits=0; return null;
        }
        if(board.equals(session) && seq<=last) return null;
        if(!board.equals(session) || now-at>400 || now<at) { previous=null; hits=0; }
        last=seq; board=session; at=now;
        Hit single=null;
        ambiguous=false;
        for(Hit h:objects) {
            if(!(vehicle?ImageFollow.vehicle(h.kind):"person".equals(h.kind))) continue;
            if(single!=null) { ambiguous=true; previous=null; hits=0; return null; }
            single=h;
        }
        if(single==null || !single.valid()) { previous=null; hits=0; return null; }
        hits=previous!=null && previous.same(single)?hits+1:1;
        previous=single;
        return hits==3?single:null;
    }
}
