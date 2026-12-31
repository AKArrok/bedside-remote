package local.bedside.remote;

import android.graphics.*;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

// A single recyclable list. Positions in this list are never Roon item IDs.
final class LibraryList extends FrameLayout {
    private static final int ACCENT=0xffffbd89, WHITE=0xfffaf7f4, MUTED=0xffbbb5b0;
    private final MainActivity a;
    private final ListView list;
    private final TextView bubble,footer;
    private final Rail rail;
    private final ArrayList<JSONObject> rows=new ArrayList<>();
    private final Adapter adapter=new Adapter();
    private final boolean albums,indexed;
    private final ExecutorService pool;
    private final Bridge bridge;
    private final String revision;
    private final LruCache<Integer,Bitmap> cache=new LruCache<>(48);
    private volatile boolean active=true;
    private final Consumer<JSONObject> choose;
    private int restore=-1,restoreY;
    static final class Position {
        int index,y;
        Position(int i,int top){index=i;y=top;}
    }
    LibraryList(MainActivity a,boolean albums,boolean indexed,String revision,ExecutorService pool,Consumer<JSONObject> choose){
        super(a);this.a=a;this.albums=albums;this.indexed=indexed;this.revision=revision;
        this.pool=pool;this.choose=choose;bridge=a.remote.connection();
        list=new ListView(a);
        list.setDivider(null);list.setDividerHeight(0);list.setOverScrollMode(OVER_SCROLL_NEVER);
        list.setVerticalScrollBarEnabled(!indexed);
        list.setScrollBarStyle(SCROLLBARS_INSIDE_INSET);
        footer=label(13,MUTED);footer.setGravity(Gravity.CENTER);
        footer.setPadding(0,a.dp(14),0,a.dp(14));
        list.addFooterView(footer,null,false);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p,v,i,id)->{if(i<rows.size())choose.accept(rows.get(i));});
        LayoutParams bounds=new LayoutParams(-1,-1);
        if(indexed)bounds.rightMargin=a.dp(29);
        addView(list,bounds);
        bubble=label(31,0xff231810);bubble.setGravity(Gravity.CENTER);
        bubble.setBackground(a.surface(ACCENT));bubble.setVisibility(GONE);
        LayoutParams tip=new LayoutParams(a.dp(58),a.dp(58),Gravity.END|Gravity.CENTER_VERTICAL);
        tip.rightMargin=a.dp(38);addView(bubble,tip);
        rail=new Rail();addView(rail,new LayoutParams(a.dp(28),-1,Gravity.END));
        rail.setVisibility(GONE);
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int state){if(state==SCROLL_STATE_TOUCH_SCROLL)restore=-1;}
            public void onScroll(AbsListView v,int first,int shown,int total){
                if(first<rows.size()){rail.current=letter(rows.get(first));rail.invalidate();}
            }
        });
    }
    void stop(){active=false;cache.evictAll();}
    Position position(){
        int first=list.getFirstVisiblePosition();
        View v=list.getChildAt(0);
        return new Position(first<rows.size()?rows.get(first).optInt("index"):-1,v==null?0:v.getTop());
    }
    void restore(Position pos){if(pos!=null){restore=pos.index;restoreY=pos.y;}}
    private String letter(JSONObject item){return item.optString("initial","#");}
    void append(JSONObject page){
        JSONArray data=page.optJSONArray("rows");
        if(data==null)return;
        boolean more=page.optBoolean("more");
        Position anchor=position();
        for(int i=0;i<data.length();i++)if(data.optJSONObject(i)!=null)rows.add(data.optJSONObject(i));
        if(indexed&&!more){
            // Stable within each initial. Keep the original server indices for selection and artwork.
            rows.sort(Comparator.comparing(this::letter));
            rail.sections.clear();
            for(int i=0;i<rows.size();i++)rail.sections.putIfAbsent(letter(rows.get(i)),i);
            rail.setVisibility(rail.sections.size()>1?VISIBLE:GONE);rail.invalidate();
        }
        footer.setText(more?"正在加载更多…":rows.isEmpty()?"没有找到内容":"共 "+rows.size()+" 项");
        footer.setOnClickListener(null);
        adapter.notifyDataSetChanged();
        if(!more){
            int wanted=restore>=0?restore:anchor.index;
            if(wanted>=0&&(restore>=0||list.getFirstVisiblePosition()>0)){
                for(int i=0;i<rows.size();i++)if(rows.get(i).optInt("index")==wanted){
                    list.setSelectionFromTop(i,restore>=0?restoreY:anchor.y);break;
                }
            }
            restore=-1;
        }
    }
    void retry(Runnable action){
        footer.setText("加载中断，点此重试");
        footer.setOnClickListener(v->{footer.setOnClickListener(null);footer.setText("正在加载更多…");action.run();});
    }
    private TextView label(int size,int color){
        TextView t=new TextView(a);t.setTextSize(size);t.setTextColor(color);t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);t.setIncludeFontPadding(false);return t;
    }
    private final class Cell extends LinearLayout{
        final TextView name=label(16,WHITE),by=label(13,MUTED);
        final ImageView image;
        volatile int bound=-1;
        Cell(){
            super(a);setGravity(Gravity.CENTER_VERTICAL);setOrientation(HORIZONTAL);
            setPadding(0,a.dp(6),a.dp(6),a.dp(6));setMinimumHeight(a.dp(albums?69:59));
            image=new Sleeve(a,8,"album",null);
            if(albums){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(a.dp(52),a.dp(52));
                lp.rightMargin=a.dp(12);addView(image,lp);
            }
            LinearLayout labels=a.column(null);addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            name.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            name.setMaxLines(2);by.setPadding(0,a.dp(4),0,0);labels.addView(name);labels.addView(by);
        }
        void bind(JSONObject item){
            int index=item.optInt("index");
            name.setText(item.optString("title"));by.setText(item.optString("subtitle"));
            by.setVisibility(by.length()==0?GONE:VISIBLE);
            if(!albums||bound==index)return;
            bound=index;
            Bitmap cached=cache.get(index);image.setImageBitmap(cached);
            if(cached!=null||!item.optBoolean("thumbnail")||!active)return;
            pool.execute(()->{
                if(!active||bound!=index)return;
                try{
                    byte[] bytes=bridge.thumbnail(revision,index);
                    BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                    if(opts.outWidth>512||opts.outHeight>512||opts.outWidth<1||opts.outHeight<1)return;
                    Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                    if(bitmap==null||!active)return;
                    cache.put(index,bitmap);
                    a.runOnUiThread(()->{if(active&&bound==index)image.setImageBitmap(bitmap);});
                }catch(Exception ignored){}
            });
        }
    }
    private final class Adapter extends BaseAdapter {
        public int getCount(){return rows.size();}
        public JSONObject getItem(int i){return rows.get(i);}
        public long getItemId(int i){return getItem(i).optInt("index");}
        public boolean hasStableIds(){return true;}
        public View getView(int i,View reusable,ViewGroup parent){
            Cell cell=reusable instanceof Cell?(Cell)reusable:new Cell();
            cell.bind(rows.get(i));return cell;
        }
    }
    private final class Rail extends View{
        final LinkedHashMap<String,Integer> sections=new LinkedHashMap<>();
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        String current="",pressed="";
        Rail(){super(a);setContentDescription("快速索引，点按或上下滑动");setClickable(true);}
        float spacing(){return Math.min(a.dp(23),getHeight()/(float)Math.max(1,sections.size()));}
        float top(){return (getHeight()-spacing()*sections.size())/2;}
        protected void onDraw(Canvas canvas){
            float gap=spacing(),cx=getWidth()/2f,y=top()+gap/2;
            ink.setTextSize(Math.min(a.dp(11),gap*.72f));ink.setTextAlign(Paint.Align.CENTER);
            ink.setTypeface(Typeface.DEFAULT_BOLD);
            for(String key:sections.keySet()){
                boolean selected=key.equals(pressed.isEmpty()?current:pressed);
                if(selected){ink.setColor(ACCENT);canvas.drawCircle(cx,y,Math.min(a.dp(9),gap*.5f),ink);}
                ink.setColor(selected?0xff24170e:0xffdab79e);
                canvas.drawText(key,cx,y-(ink.ascent()+ink.descent())/2,ink);y+=gap;
            }
        }
        public boolean onTouchEvent(MotionEvent e){
            if(sections.isEmpty()||getHeight()<1)return false;
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                if(e.getY()<top()||e.getY()>getHeight()-top())return false;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                getParent().requestDisallowInterceptTouchEvent(false);
                pressed="";invalidate();bubble.setVisibility(GONE);return true;
            }
            int i=Math.max(0,Math.min(sections.size()-1,(int)((e.getY()-top())/spacing())));
            String key=new ArrayList<>(sections.keySet()).get(i);
            if(!pressed.equals(key)){
                pressed=key;invalidate();bubble.setText(key);bubble.setVisibility(VISIBLE);
                bubble.setTranslationY(Math.max(-getHeight()/2f+a.dp(32),Math.min(getHeight()/2f-a.dp(32),e.getY()-getHeight()/2f)));
                list.setSelectionFromTop(sections.get(key),0);
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            return true;
        }
    }
}
