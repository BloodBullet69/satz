package ink.satz;

/** Quantized alternatives for one tap, retained only until confirmation. */
final class TouchTap {
    final String profile,physical,neighbor;
    private final int physicalBin,neighborBin;

    TouchTap(String profile,String physical,String neighbor,int physicalBin,int neighborBin){
        this.profile=profile;this.physical=physical;this.neighbor=neighbor;
        this.physicalBin=physicalBin;this.neighborBin=neighborBin;
    }

    int binFor(String letter){
        if(physical.equals(letter))return physicalBin;
        return neighbor.equals(letter)?neighborBin:-1;
    }
}
