package org.json;
/** Host compilation only; actual Android JSON implementation is used by the APK. */
public class JSONObject {
    public JSONObject(){}
    public JSONObject(String s){throw new UnsupportedOperationException();}
    public JSONObject put(String k,Object v){throw new UnsupportedOperationException("Not used in graph test");}
    public String optString(String k){throw new UnsupportedOperationException();}
    public String optString(String k,String def){throw new UnsupportedOperationException();}
    public int optInt(String k){throw new UnsupportedOperationException();}
    public int optInt(String k,int v){throw new UnsupportedOperationException();}
    public JSONObject optJSONObject(String k){throw new UnsupportedOperationException();}
    public JSONArray optJSONArray(String k){throw new UnsupportedOperationException();}
    public JSONArray getJSONArray(String k){throw new UnsupportedOperationException();}
    public String toString(int i){throw new UnsupportedOperationException();}
}
