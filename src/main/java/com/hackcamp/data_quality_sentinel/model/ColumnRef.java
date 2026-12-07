package com.hackcamp.data_quality_sentinel.model; //location of the class file

/**
 * Public final class ColumnRef is going to hold an object of the reference of a column in a table.
 *  This column will compare our safe name that we have already chosen with the one inside 
 */
public final class ColumnRef{
     private String displayName;
    private final String safeName; //safe name that we create like "c3", because it protects us against some sql injection too and it 
    // helps the code to not crash if there is a column name that is messy (e.g., "first name" with space)

    public ColumnRef(String displayName, String safeName){
        this.displayName = displayName;
        this.safeName = safeName;
    }

    public String getSafeName(){
        return safeName;
    }

    public String displayName(){
        return displayName;
    }

    @Override public String toString(){
        return displayName () + " (" + getSafeName()+ ") ";
    }

}