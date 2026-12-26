package com.axuan.vivoislandplus;
import java.io.*;
import java.util.*;
/** Resolve the official music path by notification protocol and actual call edges. */
final class MusicResolver {
 interface Match { boolean accepts(DexIndex.MethodData method)throws IOException; }
 static final class Plan {
  final DexIndex.Ref sourceChange,gate,islandList,playerList,notificationSender;
  Plan(DexIndex.Ref sourceChange,DexIndex.Ref gate,DexIndex.Ref islandList,DexIndex.Ref playerList,DexIndex.Ref sender){this.sourceChange=sourceChange;this.gate=gate;this.islandList=islandList;this.playerList=playerList;notificationSender=sender;}
  String describe(){return "sourceChange="+sourceChange+"\ngate="+gate+"\nislandList="+islandList+"\nplayerList="+playerList+"\nnotificationSender="+notificationSender;}
 }
 static Plan discover(DexIndex index)throws IOException {
  DexIndex.MethodData change=unique(index,"music source dispatch",m -> !m.isStatic()
    && (m.ref.type.equals("(Ljava/lang/String;III)V")
        || m.ref.type.equals("(Ljava/lang/String;IIIZ)V")
           && m.facts().strings.contains("key_force_release")
           && (calls(m,"Landroid/os/Bundle;","putBoolean")
               || calls(m,"Landroid/os/BaseBundle;","putBoolean")))
    && index.extendsType(m.ref.owner,"Landroid/app/Application;")
    && m.facts().strings.containsAll(Arrays.asList("music_pkg_key","music_play_state","playing_list_size_key"))
    && calls(m,"Landroid/os/Handler;","sendMessageDelayed"));
  DexIndex.MethodData gate=unique(index,"resident music admission",m -> m.isStatic()
    && m.ref.type.equals("(Landroid/content/Context;Ljava/lang/String;)Z")
    && calls(m,"Landroid/text/TextUtils;","isEmpty") && calls(m,"Ljava/lang/String;","startsWith")
    && (m.facts().fields.stream().anyMatch(f -> f.owner.equals(change.ref.owner)&&f.type.equals("Ljava/util/List;"))
        || m.facts().strings.contains("resident_music_app_white_list")));
  DexIndex.MethodData sender=unique(index,"official island notification sender",m -> !m.isStatic()
    && m.facts().strings.containsAll(Arrays.asList("notification.superx.island","island.superx.rightInfo.waveState"))
    && calls(m,"Landroid/app/NotificationManager;","notify"));
  Set<DexIndex.Ref> candidates=new LinkedHashSet<>();
  for(DexIndex.Ref r:sender.facts().calls) {
   DexIndex.MethodData target=index.get(r);
   if(target!=null && !target.isStatic() && r.type.equals("()Ljava/util/List;")
     && target.facts().instructions<=8 && target.facts().calls.isEmpty()
     && target.facts().fields.stream().anyMatch(f->f.owner.equals(r.owner)&&f.type.equals("Ljava/util/List;"))) candidates.add(r);
  }
  DexIndex.Ref islandList,playerList=null;
  if(candidates.size()==1)islandList=candidates.iterator().next();
  else if(candidates.isEmpty()&&!calls(sender,"Ljava/util/List;","contains")) {
   // Newer releases use explicit per-app preferences with separate defaults.
   // Extend only their fallback lists, preserving explicit opt-outs/global switches.
   List<DexIndex.MethodData> aggregates=new ArrayList<>();
   for(DexIndex.Ref r:sender.facts().calls) {
    DexIndex.MethodData m=index.get(r);
    if(m!=null&&r.type.equals("(Landroid/content/Context;Ljava/lang/String;)Z")
      &&m.facts().text("isIslandOn pkg=")&&m.facts().text("globalOn="))aggregates.add(m);
   }
   if(aggregates.size()!=1)throw new IOException("Missing/ambiguous per-app island admission");
   DexIndex.MethodData aggregate=aggregates.get(0);
   islandList=preferenceDefaultList(index,aggregate,"island");
   playerList=preferenceDefaultList(index,aggregate,"show_in_player");
  } else throw new IOException("Missing/ambiguous island list getter: "+candidates);
  return new Plan(change.ref,gate.ref,islandList,playerList,sender.ref);
 }
 static DexIndex.Ref preferenceDefaultList(DexIndex index,DexIndex.MethodData aggregate,String key)throws IOException {
  List<DexIndex.MethodData> readers=new ArrayList<>();
  for(DexIndex.Ref r:aggregate.facts().calls) {
   DexIndex.MethodData m=index.get(r);
   if(m!=null&&r.type.equals("(Landroid/content/Context;Ljava/lang/String;)Z")&&m.facts().strings.contains(key))readers.add(m);
  }
  if(readers.size()!=1)throw new IOException("Missing/ambiguous music preference reader: "+key);
  Set<DexIndex.Ref> result=new LinkedHashSet<>();
  for(DexIndex.Ref r:readers.get(0).facts().calls) {
   DexIndex.MethodData fallback=index.get(r);
   if(fallback==null||!(r.type.equals("(Ljava/lang/String;)Z")||r.type.equals("(Landroid/content/Context;Ljava/lang/String;)Z")))continue;
   collectDefaultLists(index,fallback,0,new HashSet<>(),result);
  }
  if(result.size()!=1)throw new IOException("Missing/ambiguous default list for "+key+": "+result);
  return result.iterator().next();
 }
 static void collectDefaultLists(DexIndex index,DexIndex.MethodData method,int depth,Set<DexIndex.Ref> seen,Set<DexIndex.Ref> result)throws IOException {
  if(depth>2||!seen.add(method.ref))return;
  for(DexIndex.Ref r:method.facts().calls) {
   DexIndex.MethodData target=index.get(r);if(target==null)continue;
   if(r.type.equals("()Ljava/util/List;")
     &&(calls(method,"Ljava/util/List;","contains")||calls(method,"Ljava/util/List;","iterator")))result.add(r);
   else if(r.type.equals("(Ljava/lang/String;)Z")||r.type.equals("(Landroid/content/Context;Ljava/lang/String;)Z"))
    collectDefaultLists(index,target,depth+1,seen,result);
  }
 }
 static DexIndex.MethodData unique(DexIndex index,String role,Match match)throws IOException {
  List<DexIndex.MethodData> found=new ArrayList<>();for(DexIndex.MethodData m:index.methods.values())if(match.accepts(m))found.add(m);
  if(found.size()!=1)throw new IOException("Missing/ambiguous "+role+": "+found.size());return found.get(0);
 }
 static boolean calls(DexIndex.MethodData method,String owner,String name)throws IOException {
  for(DexIndex.Ref r:method.facts().calls)if(owner.equals(r.owner)&&name.equals(r.name))return true;return false;
 }
}
