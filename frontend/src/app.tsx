import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { createRoot, type Root } from "react-dom/client";
import { createPortal } from "react-dom";
import type { AnalyticsModel } from "./charts";
import { CoverflowGallery, type GallerySlide } from "./coverflow-gallery";

type LegacyRouteModel = {
  page: string;
  tab: string;
  raw: string;
  html: string;
  header: string;
  footer: string;
  dock: string;
  revision: number;
  same: boolean;
  scrollY: number;
  sideScroll: number;
  focusId?: string;
  focusStart?: number | null;
  analytics?: AnalyticsModel | null;
  serviceMetrics?: Array<Record<string, unknown>>;
};

type CopiMineWindow = Window & {
  CM?: any;
  CM6?: {
    request: (path: string, options?: { method?: string; body?: unknown }) => Promise<any>;
    canAdmin?: () => boolean;
    can?: (permission: string) => boolean;
    sessionUser?: any;
  };
  CM6Domain?: any;
  CMBlueMap?: any;
  CMAccountLink?: { state: () => { user?: any; pending?: { name?: string; expiresAt?: number } | null } };
  CMDomain?: { markdown?: (source: string) => string };
  CM72?: { galleryIndex?: number };
  CMAnalyticsReactModel?: AnalyticsModel | null;
  CMSiteMotion?: any;
  icon?: (name: string, className?: string) => string;
  CopimineReactBridge?: { render: (model: LegacyRouteModel) => void };
};

declare const window: CopiMineWindow;

const iconMarkup = (name: string, className = "") => {
  const html = window.icon?.(name, className) || "";
  return <span className={className} aria-hidden="true" dangerouslySetInnerHTML={{ __html: html }} />;
};

function ServerHero() {
  const model = window.CM?.state || {};
  const config = model.config || {};
  const heroRef = useRef<HTMLElement | null>(null);
  const photos = [
    { id: "spawn-day", src: "assets/photos/copimine-spawn-day.webp", position: "50% 52%" },
    { id: "sunset-house", src: "assets/photos/copimine-sunset-house.webp", position: "50% 55%" },
    { id: "riverside-house", src: "assets/photos/copimine-riverside-house.webp", position: "50% 60%" },
    { id: "water-house", src: "assets/photos/copimine-water-house.webp", position: "50% 58%" },
    { id: "night", src: "assets/photos/copimine-night.webp", position: "50% 55%" },
  ];
  const lines = String(config.headline || "CopiMine —\nMinecraft-сервер.").split(/\r?\n/);
  const first = lines.shift()?.trim() || "CopiMine";
  const second = lines.join(" ").trim();
  const address = config.serverIp || "copimine.ru";

  useLayoutEffect(() => window.CMSiteMotion?.heroAtmosphere?.(heroRef.current), []);

  return (
    <section ref={heroRef} className="cm72-hero cm-react-hero">
      <div className="cm72-hero-frames" aria-hidden="true">
        <div className="cm72-hero-camera">
          {photos.map((photo, index) => <picture key={photo.id}>
            {/* AVIF вдвое легче webp при том же виде; webp остаётся запасным. */}
            <source
              type="image/avif"
              srcSet={[800, 1440].map(w => `${window.CM.asset(photo.src.replace(/\.webp$/, `-${w}.avif`))} ${w}w`).join(", ")}
              sizes="100vw"
            />
            <img
              className="cm72-hero-photo"
              data-hero-frame=""
              data-active={index === 0 ? "true" : "false"}
              src={window.CM.asset(photo.src)}
              style={{ objectPosition: photo.position }}
              alt=""
              loading={index === 0 ? "eager" : "lazy"}
              decoding="async"
              fetchPriority={index === 0 ? "high" : "auto"}
            />
          </picture>)}
        </div>
      </div>
      <div className="cm72-hero-content">
        <h1 className="cm-react-hero-title">
          {first}{second && <><br /><span>{second}</span></>}
        </h1>
        <div className="cm-react-hero-actions">
          <button className="btn primary cm72-start" type="button" data-action="play">Начать играть {iconMarkup("arrow-right")}</button>
          <a className="btn ghost" href="#map">{iconMarkup("map")}Посмотреть карту</a>
        </div>
        <button className="cm72-address" type="button" data-action="copy-ip" aria-label={"Скопировать адрес сервера " + address}>
          <span>{address}</span>{iconMarkup("copy")}
        </button>
      </div>
    </section>
  );
}

function GalleryLightbox({ slides, index, onClose, onStep }: {
  slides: GallerySlide[];
  index: number;
  onClose: () => void;
  onStep: (delta: number) => void;
}) {
  const closeRef = useRef<HTMLButtonElement | null>(null);
  const actions = useRef({ onClose, onStep });
  actions.current = { onClose, onStep };
  const slide = slides[index];
  const count = slides.length;

  useEffect(() => {
    const previousFocus = document.activeElement as HTMLElement | null;
    closeRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") { event.preventDefault(); actions.current.onClose(); }
      if (event.key === "ArrowRight") { event.preventDefault(); actions.current.onStep(1); }
      if (event.key === "ArrowLeft") { event.preventDefault(); actions.current.onStep(-1); }
    };
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("keydown", onKey);
      document.body.style.overflow = previousOverflow;
      previousFocus?.focus?.();
    };
  }, []);

  return createPortal(
    <div className="cm-lightbox" role="dialog" aria-modal="true" aria-label={"Просмотр скриншота: " + (slide?.title || "")} onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}>
      <header className="cm-lightbox-bar">
        <span className="cm-lightbox-count">{index + 1} <i>/ {count}</i></span>
        <button ref={closeRef} className="cm-lightbox-close" type="button" aria-label="Закрыть просмотр" onClick={onClose}>{iconMarkup("x")}</button>
      </header>
      {count > 1 && <button className="cm-lightbox-arrow prev" type="button" aria-label="Предыдущий скриншот" onClick={() => onStep(-1)}>{iconMarkup("arrow-left")}</button>}
      <figure className="cm-lightbox-figure">
        <img key={slide?.src} src={window.CM.asset(slide?.src || "")} alt={slide?.alt || slide?.title || ""} />
        <figcaption>
          <strong>{slide?.title || ""}</strong>
          {slide?.caption && <span>{slide.caption}</span>}
        </figcaption>
      </figure>
      {count > 1 && <button className="cm-lightbox-arrow next" type="button" aria-label="Следующий скриншот" onClick={() => onStep(1)}>{iconMarkup("arrow-right")}</button>}
    </div>,
    document.body
  );
}

function ProductCard({ product }: { product: any }) {
  const M = window.CM;
  return (
    <article className="product reveal">
      <div className="product-image">
        <span className="tag">{product.category}</span>
        <img src={M.asset(product.image)} alt={product.name} width={86} height={86} loading="lazy" />
        <button className="icon-btn" type="button" data-action="product" data-id={product.id} aria-label={"Подробнее: " + product.name}>{iconMarkup("arrow-up-right")}</button>
      </div>
      <div className="product-body">
        <h3><button type="button" data-action="product" data-id={product.id}>{product.name}</button></h3>
        <p>{product.description}</p>
        <div className="product-bottom"><span className="price">{Number(product.price).toLocaleString("ru-RU")} <small>{product.currency}</small></span><button className="btn" type="button" data-action="add-cart" data-id={product.id}>{iconMarkup("plus")}В корзину</button></div>
      </div>
    </article>
  );
}

function MapPreview() {
  return (
    <a href="#map" className="cm72-map-image cm72-map-preview" aria-label="Открыть карту миров CopiMine">
      <img src={window.CM.asset("assets/img/map-world.webp")} alt="" loading="lazy" decoding="async" />
      <div className="cm72-map-preview-content">
        <div className="cm72-map-preview-brand"><img src={window.CM.asset("assets/img/brands/bluemap.webp")} alt="BlueMap" loading="lazy" /><strong>Карта миров</strong></div>
        <span className="cm72-map-preview-link">Открыть {iconMarkup("arrow-up-right")}</span>
      </div>
    </a>
  );
}

function getGallery(): GallerySlide[] {
  return (window.CM?.state?.gallery || [])
    .filter((item: GallerySlide & { published?: boolean; kind?: string }) => item.published && item.kind !== "map" && !String(item.src || "").includes("/map/"))
    .sort((a: any, b: any) => ((a.position || 999) - (b.position || 999)));
}

function HomePage() {
  const M = window.CM;
  const state = M.state;
  const gallery = getGallery();
  const items = ["return_stone", "infinite_torch", "pohuy_na_debaffy_amulet", "gde_moy_lut_blyat_compass"]
    .map((id) => M.item(id))
    .filter((product: any) => product?.enabled);
  const faq = (state.faq || []).filter((entry: any) => entry.published);
  const [lightbox, setLightbox] = useState<number | null>(null);
  const stepLightbox = (delta: number) => setLightbox((current) => {
    if (current === null || !gallery.length) return null;
    return (current + delta + gallery.length) % gallery.length;
  });

  return (
    <>
      <ServerHero />
      <nav className="civic-links" aria-label="Сервисы сервера">
        <a href="/play">Скачать мод</a><a href="/elections">Выборы</a><a href="#mapart">Фотокарты</a><a href="/support">Поддержка</a>
      </nav>
      <CoverflowGallery slides={gallery} startIndex={window.CM72?.galleryIndex || 0} asset={M.asset} onOpen={(_, index) => setLightbox(index)} />
      {lightbox !== null && gallery[lightbox] && <GalleryLightbox slides={gallery} index={lightbox} onClose={() => setLightbox(null)} onStep={stepLightbox} />}
      <section className="cm72-shop-section cm72-reveal cm-react-shop-section">
        <div className="cm72-section-heading"><div><h2>Магазин</h2></div><a className="text-link" href="#shop">Весь каталог {iconMarkup("arrow-right")}</a></div>
        <div className="product-grid four">{items.map((product: any) => <ProductCard key={product.id} product={product} />)}</div>
      </section>
      <section className="cm72-map-section cm72-reveal cm-react-map-section">
        <MapPreview />
      </section>
      {faq.length > 0 && <section className="cm72-faq cm72-reveal">
        <div><h2>FAQ</h2><a className="text-link" href="#faq">Все вопросы {iconMarkup("arrow-right")}</a></div>
        <div className="faq-list">{faq.map((entry: any) => <details key={entry.id || entry.question} name="cm72-faq"><summary>{entry.question}{iconMarkup("plus")}</summary><p>{entry.answer}</p></details>)}</div>
      </section>}
    </>
  );
}

function fileBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || "").split(",")[1] || "");
    reader.onerror = () => reject(new Error("Не удалось прочитать файл."));
    reader.readAsDataURL(file);
  });
}

type Photo = {id:string; tiles?:string[]; title:string; cols:number; rows:number; status:string; reason:string};
type Album = {photos:Photo[]; total:number; limit:number|null; more:boolean};
const tones = [[89,125,39],[109,153,48],[127,178,56],[67,94,29],[174,164,115],[213,201,140],[247,233,163],[130,123,86],[140,140,140],[171,171,171],[199,199,199],[105,105,105],[180,0,0],[220,0,0],[255,0,0],[135,0,0],[112,112,180],[138,138,220],[160,160,255],[84,84,135],[117,117,117],[144,144,144],[167,167,167],[88,88,88],[0,87,0],[0,106,0],[0,124,0],[0,65,0],[180,180,180],[220,220,220],[255,255,255],[135,135,135],[115,118,129],[141,144,158],[164,168,184],[86,88,97],[106,76,54],[130,94,66],[151,109,77],[79,57,40],[79,79,79],[96,96,96],[112,112,112],[59,59,59],[45,45,180],[55,55,220],[64,64,255],[33,33,135],[100,84,50],[123,102,62],[143,119,72],[75,63,38],[180,177,172],[220,217,211],[255,252,245],[135,133,129],[152,89,36],[186,109,44],[216,127,51],[114,67,27],[125,53,152],[153,65,186],[178,76,216],[94,40,114],[72,108,152],[88,132,186],[102,153,216],[54,81,114],[161,161,36],[197,197,44],[229,229,51],[121,121,27],[89,144,17],[109,176,21],[127,204,25],[67,108,13],[170,89,116],[208,109,142],[242,127,165],[128,67,87],[53,53,53],[65,65,65],[76,76,76],[40,40,40],[108,108,108],[132,132,132],[153,153,153],[81,81,81],[53,89,108],[65,109,132],[76,127,153],[40,67,81],[89,44,125],[109,54,153],[127,63,178],[67,33,94],[36,53,125],[44,65,153],[51,76,178],[27,40,94],[72,53,36],[88,65,44],[102,76,51],[54,40,27],[72,89,36],[88,109,44],[102,127,51],[54,67,27],[108,36,36],[132,44,44],[153,51,51],[81,27,27],[17,17,17],[21,21,21],[25,25,25],[13,13,13],[176,168,54],[215,205,66],[250,238,77],[132,126,40],[64,154,150],[79,188,183],[92,219,213],[48,115,112],[52,90,180],[63,110,220],[74,128,255],[39,67,135],[0,153,40],[0,187,50],[0,217,58],[0,114,30],[91,60,34],[111,74,42],[129,86,49],[68,45,25],[79,1,0],[96,1,0],[112,2,0],[59,1,0],[147,124,113],[180,152,138],[209,177,161],[110,93,85],[112,57,25],[137,70,31],[159,82,36],[84,43,19],[105,61,76],[128,75,93],[149,87,108],[78,46,57],[79,76,97],[96,93,119],[112,108,138],[59,57,73],[131,93,25],[160,114,31],[186,133,36],[98,70,19],[72,82,37],[88,100,45],[103,117,53],[54,61,28],[112,54,55],[138,66,67],[160,77,78],[84,40,41],[40,28,24],[49,35,30],[57,41,35],[30,21,18],[95,75,69],[116,92,84],[135,107,98],[71,56,51],[61,64,64],[75,79,79],[87,92,92],[46,48,48],[86,51,62],[105,62,75],[122,73,88],[64,38,46],[53,43,64],[65,53,79],[76,62,92],[40,32,48],[53,35,24],[65,43,30],[76,50,35],[40,26,18],[53,57,29],[65,70,36],[76,82,42],[40,43,22],[100,42,32],[122,51,39],[142,60,46],[75,31,24],[26,15,11],[31,18,13],[37,22,16],[19,11,8],[133,33,34],[163,41,42],[189,48,49],[100,25,25],[104,44,68],[127,54,83],[148,63,97],[78,33,51],[64,17,20],[79,21,25],[92,25,29],[48,13,15],[15,88,94],[18,108,115],[22,126,134],[11,66,70],[40,100,98],[50,122,120],[58,142,140],[30,75,74],[60,31,43],[74,37,53],[86,44,62],[45,23,32],[14,127,93],[17,155,114],[20,180,133],[10,95,70],[70,70,70],[86,86,86],[100,100,100],[52,52,52],[152,123,103],[186,150,126],[216,175,147],[114,92,77],[89,117,105],[109,144,129],[127,167,150],[67,88,79]];
const statusLabel:Record<string,string> = {APPROVED:"Можно печатать", PENDING:"На проверке", DECLINED:"Отклонено", ARCHIVED:"В архиве"};

type Pickup = {id:string; itemId:string; total:number; claimable:boolean; status:string; deliveryStatus:string};
type CabinetData = {balance:number; walletStatus:string; orders:Pickup[]};
type Register = {
  label:string; notice:string; cycle:number; round:number; turnout:number; canVote:boolean;
  president:string; termEnd:number; candidates:{name:string;program:string}[];
  mandates:{title:string;body:string;createdAt:number}[];
};

function ServiceLinks({admin=false}:{admin?:boolean}){
  const [panel,show]=useState<"orders"|"elections"|"">("");
  const [ledger,bank]=useState<CabinetData>();
  const [record,civic]=useState<Register>();
  const [error,warn]=useState("");
  const [seq,refresh]=useState(0);
  useEffect(()=>{
    if(!panel)return;
    const controller=new AbortController();
    const update=async()=>{
      try{
        const result=await fetch(panel==="orders"?"/api/v7/shop/orders":"/api/elections",
          {cache:"no-store",credentials:"same-origin",signal:controller.signal});
        if(!result.ok)throw Error(result.status===401?"Войдите в личный кабинет.":result.status===409?
          "Привяжите Minecraft в настройках.":"Сейчас данные недоступны. Обновите раздел позже.");
        const data=await result.json();
        if(controller.signal.aborted)return;
        if(panel==="orders"&&Array.isArray(data.orders)&&Number.isSafeInteger(data.balance))bank(data);
        else if(panel==="elections"&&Array.isArray(data.mandates)&&Array.isArray(data.candidates))civic(data);
        else throw Error("Сервер не вернул данные раздела.");
        warn("");
      }catch(e:any){
        if(!controller.signal.aborted){bank(undefined);civic(undefined);warn(e.message)}
      }
    };
    void update();
    const onFocus=()=>{if(!document.hidden)refresh(s=>s+1)};
    document.addEventListener("visibilitychange",onFocus);
    const timer=setInterval(onFocus,60000);
    return ()=>{controller.abort();clearInterval(timer);document.removeEventListener("visibilitychange",onFocus)};
  },[panel,seq]);
  const toggle=(next:typeof panel)=>{bank(undefined);civic(undefined);warn("");show(next===panel?"":next)};
  const fmt=(n:number)=>new Intl.NumberFormat("ru-RU").format(n)+" АР";
  return <div className={admin?"container":"service-links"}>
    <nav className="civic-links" aria-label="Разделы сервера">
      {!admin&&<button type="button" aria-expanded={panel==="orders"} onClick={()=>toggle("orders")}>Банк и выдача</button>}
      <a href={admin?"#mapart/review":"#mapart"}>{admin?"Проверить фото":"Мои фотографии"}</a>
      <button type="button" aria-expanded={panel==="elections"} onClick={()=>toggle("elections")}>Выборы и законы</button>
      {admin?<><a href="/admin/elections">Комиссия</a><a href="/admin/support">Обращения</a><a href="/admin/cm">История CM</a></>:
       <><a href="/support">Мои обращения</a><a href="/play">Мод для игры</a></>}
    </nav>
    {panel&&<section className="panel cm-cabinet" aria-live="polite">
      <div className="civic-links"><h2>{panel==="orders"?"Счёт и покупки за АР":"Реестр выборов"}</h2>
      <button type="button" onClick={()=>refresh(s=>s+1)}>Обновить</button>
      <button type="button" onClick={()=>toggle("")}>Свернуть</button></div>
      {error?<p role="alert">{error}</p>:ledger&&panel==="orders"?<>
        <h3>{fmt(ledger.balance)} {ledger.walletStatus==="FROZEN"&&"· Счёт заморожен"}</h3>
        <p>Готово к выдаче в лавке: {ledger.orders.filter(x=>x.claimable).length}. Чтобы забрать покупку, освободите место в инвентаре и откройте лавку в игре.</p>
        <nav className="civic-links"><a href="#account/transfers">Переводы</a><a href="#shop">Магазин</a></nav>
        {!ledger.orders.length&&<p>Покупок за АР пока нет.</p>}
        {ledger.orders.map(o=><details key={o.id}><summary>{window.CM?.item?.(o.itemId)?.name||o.itemId} · {fmt(o.total)} · {o.claimable?"Можно забрать":
          ["DELIVERED","CLAIMED"].includes(o.status)||o.deliveryStatus==="DELIVERED"?"Выдано":o.status==="REFUNDED"?"Возврат":"На сверке"}</summary>
          <p>Номер заказа <code>{o.id}</code></p></details>)}
      </>:record&&panel==="elections"?<>
        <h3>{record.label}</h3><p>Цикл {record.cycle} · тур {record.round} · голосов {record.turnout}</p>
        <p>{record.notice}</p>{record.canVote&&<p>Для голосования нажмите Shift + ПКМ по трибуне в игре.</p>}
        {record.president&&<p>Президент <b>{record.president}</b>{record.termEnd?" до "+new Date(record.termEnd).toLocaleDateString("ru-RU"):""}</p>}
        {record.mandates.map(m=><details key={m.title+m.createdAt}><summary>{m.title}</summary><p>{m.body}</p></details>)}
        {record.candidates.map(c=><details key={c.name}><summary>Программа · {c.name}</summary><p>{c.program||"Пока не опубликована"}</p></details>)}
        <a className="text-link" href="/elections">Архив результатов</a>
      </>:<p>Загружаем данные…</p>}
    </section>}
  </div>
}

function MapArtPage() {
  const logged=!!window.CM?.me?.();
  const staff=window.CM6?.can?.("content.manage");
  const [file,setFile]=useState<File|null>(null);
  const [name,setName]=useState("");
  const [cols,W]=useState(3), [rows,H]=useState(2);
  const [draw,setDraw]=useState(false), [ink,color]=useState("#5cd0bd");
  const [review,queue]=useState(!!staff&&location.hash==='#mapart/review'), [page,go]=useState(0);
  const [busy,wait]=useState(false), [error,alert]=useState("");
  const [album,load]=useState<Album|null>(null), [focus,open]=useState<Photo|null>(null);
  const [cell,point]=useState(0);
  const [invite,setInvite]=useState("");
  useEffect(()=>setInvite(""),[focus?.id]);

  const stage=useRef<HTMLCanvasElement>(null), edit=useRef<HTMLCanvasElement>(null);
  const reload=()=>window.CM6!.request("/mapart/gallery?page="+page+"&review="+review).then(load).catch(e=>alert(e.message));
  useEffect(()=>{load(null);if(logged)void reload()},[logged,page,review]);
  const pick=(f?:File)=>{
    if(!f)return;
    if(!["image/png","image/jpeg"].includes(f.type)||f.size>1048576){alert("Нужен PNG или JPEG до 1 МБ.");return}
    setFile(f);setName(f.name.replace(/\.[^.]*$/,"").slice(0,26));open(null);setDraw(false);alert("");
  };
  useEffect(()=>{
    point(0);
    const ctx=stage.current?.getContext("2d");if(!ctx)return;
    const w=cols*128,h=rows*128;
    ctx.fillStyle="#202220";ctx.fillRect(0,0,w,h);
    if(draw||(!file&&!focus))return;
    const img=new Image(),url=focus?"/api/v6/mapart/view/"+focus.id:URL.createObjectURL(file!);
    img.onload=()=>{
      if(img.naturalWidth>2048||img.naturalHeight>2048){alert("Уменьшите изображение до 2048 пикселей на сторону.");return}
      ctx.drawImage(img,0,0,w,h);
      if(focus)return;
      const frame=ctx.getImageData(0,0,w,h), d=frame.data, lut=new Map<number,number[]>();
      for(let i=0;i<d.length;i+=4){
        const r=d[i]&252,g=d[i+1]&252,b=d[i+2]&252,key=(r<<16)|(g<<8)|b;
        let c=lut.get(key);
        if(!c){
          let dist=Infinity;c=tones[0];
          for(const rgb of tones){const n=(r-rgb[0])**2+(g-rgb[1])**2+(b-rgb[2])**2;if(n<dist){c=rgb;dist=n}}
          lut.set(key,c);
        }
        d[i]=c[0];d[i+1]=c[1];d[i+2]=c[2];
      }
      ctx.putImageData(frame,0,0);
    };
    img.onerror=()=>alert("Не удалось открыть фото.");img.src=url;
    return ()=>{img.onload=null;img.onerror=null;if(!focus)URL.revokeObjectURL(url)};
  },[file,focus,cols,rows,draw]);
  const change=(x:number,y:number)=>{open(null);W(x);H(y);point(0)};
  const work=async(fn:()=>Promise<void>)=>{if(busy)return;wait(true);alert("");try{await fn()}catch(e:any){alert(e.message)}finally{wait(false)}};
  const save=()=>work(async()=>{
    const image=draw?edit.current!.toDataURL("image/png").split(",")[1]:await fileBase64(file!);
    const saved=await window.CM6!.request("/mapart/image",{method:"POST",body:{name:name.trim(),width:cols,height:rows,image}});
    open({id:saved.id,title:name.trim(),cols,rows,status:"PENDING",reason:""});setDraw(false);
    go(0);queue(false);await reload();
  });
  const receive=()=>work(async()=>{
    const code=prompt("Код приглашения из альбома отправителя")?.trim();
    if(!code)return;
    const result=await window.CM6!.request("/mapart/import",{method:"POST",body:{code}});
    open(null);go(0);queue(false);await reload();
    alert(result.replay?"Уже есть в вашем альбоме.":"Копия сохранена и отправлена на проверку.");
  });
  const select=(x:Photo)=>{W(x.cols);H(x.rows);setDraw(false);setName(x.title);open(x);alert("")};
  const decide=(decision:string)=>work(async()=>{
    const reason=decision==="DECLINED"?prompt("Укажите причину отказа"):"";
    if(reason===null||!confirm((decision==="APPROVED"?"Разрешить печать":"Отклонить")+" всех карт этой работы?"))return;
    await window.CM6!.request("/mapart/review/"+focus!.id,{method:"POST",body:{decision,reason}});
    open(null);await reload();
  });
  const label=(i:number)=>(name.trim()||"Фото")+" · Р"+(1+Math.floor(i/cols))+" К"+(1+i%cols);
  const paint=(e:React.PointerEvent<HTMLCanvasElement>)=>{
    const canvas=e.currentTarget,rect=canvas.getBoundingClientRect(),ctx=canvas.getContext("2d")!;
    const x=(e.clientX-rect.left)*canvas.width/rect.width,y=(e.clientY-rect.top)*canvas.height/rect.height;
    if(e.type==="pointerdown"){canvas.setPointerCapture(e.pointerId);ctx.beginPath();ctx.moveTo(x,y)}
    if(!canvas.hasPointerCapture(e.pointerId))return;
    ctx.lineWidth=7;ctx.lineCap="round";ctx.strokeStyle=ink;ctx.lineTo(x+.01,y);ctx.stroke();
    if(e.type==="pointerup")canvas.releasePointerCapture(e.pointerId);
  };
  return <div className="cm-mapart-page">
    <div className="page-head"><div><h1>Фотокарты</h1><p>Одна рамка вмещает одну карту. Нумерация начинается сверху слева.</p></div></div>
    <div className="cm-mapart-layout"><div className="cm-mapart-work">
      <section className="panel cm-mapart-source">
        <div className="cm-mapart-tabs">
          <label className="btn ghost">Выбрать фото<input hidden type="file" accept="image/png,image/jpeg" onChange={e=>{pick(e.target.files?.[0]);e.target.value=""}}/></label>
          <button type="button" className={draw?"active":""} onClick={()=>{open(null);setDraw(true);setName("Рисунок")}}>Нарисовать</button>
          {draw&&<><input aria-label="Цвет кисти" type="color" value={ink} onChange={e=>color(e.target.value)}/>
          <button type="button" onClick={()=>{const c=edit.current!;c.getContext("2d")!.clearRect(0,0,c.width,c.height)}}>Очистить</button></>}
        </div>
        <div className="photo-wall" onDragOver={e=>e.preventDefault()} onDrop={e=>{e.preventDefault();pick(e.dataTransfer.files[0])}}>
          <div className="cm-print-wall-frame" style={{aspectRatio:cols+"/"+rows,width:Math.min(100,105*cols/rows)+"%"}}>
            <canvas ref={stage} hidden={draw} width={cols*128} height={rows*128}/>
            {draw?<canvas style={{touchAction:"none",background:"#202220"}} ref={edit} width={768} height={Math.ceil(768*rows/cols)} onPointerDown={paint} onPointerMove={paint} onPointerUp={paint}/>:
            <div className="photo-tiles" style={{gridTemplateColumns:"repeat("+cols+",1fr)"}}>
              {Array.from({length:cols*rows},(_,i)=><button type="button" aria-label={label(i)} key={i} title={label(i)} onClick={()=>point(i)} onFocus={()=>point(i)} onPointerEnter={()=>point(i)} aria-pressed={i===cell}/>)}
            </div>}
          </div>
        </div>
        <p aria-live="polite">{file||draw||focus?label(cell):"Перетащите сюда PNG или JPEG до 1 МБ"}</p>
        <small>{focus?"Цвета сохранённых карт":draw?"Изменение размера очистит холст":"Предпросмотр палитры • изображение растянется до краёв рамки"}</small>
      </section>
    </div><aside className="cm-mapart-side"><section className="panel">
      <h2>{focus?focus.title:"Размер картины"}</h2>
      <div className="cm-mapart-size">{[cols,rows].map((n,i)=><label className="field" key={i}>{i?"Ряды":"Колонки"}
        <select disabled={!!focus||busy} value={n} onChange={e=>i?change(cols,+e.target.value):change(+e.target.value,rows)}>
          {Array.from({length:16},(_,j)=><option key={j} value={j+1}>{j+1}</option>)}
        </select></label>)}</div>
      <p>Пустые карты × {cols*rows} · Рамки × {cols*rows}</p>
      {focus?<><b>{statusLabel[focus.status]}</b><p>{focus.reason}</p>
        {focus.status==="APPROVED"&&focus.tiles?.[cell]&&<>
          <p>Выберите часть на стене. Для печати введите команду в игре.</p>
          <label className="field">{label(cell)}<input readOnly onFocus={e=>e.target.select()} value={"/cmphoto "+focus.tiles[cell]}/></label>
          <button type="button" className="btn primary" onClick={()=>work(async()=>{await navigator.clipboard.writeText("/cmphoto "+focus.tiles![cell]);alert("Команда скопирована.")})}>Скопировать команду</button>
          <p>У стола картографа нажмите Shift + ПКМ с пустой картой для доступа к 12 последним частям.</p>
          {invite?<label className="field">Код для друзей на 24 часа<input readOnly onFocus={e=>e.target.select()} value={invite}/></label>:
          <button type="button" className="btn ghost" disabled={busy} onClick={()=>work(async()=>{
            if(confirm("Любой с кодом сможет сохранить копию всей работы. Новый код отменит предыдущий.")){
              const data=await window.CM6!.request("/mapart/share/"+focus.id,{method:"POST",body:{}});
              setInvite(data.code);
            }
          })}>Поделиться работой</button>}
        </>}
        {review&&focus.status==="PENDING"&&<><button className="btn primary" disabled={busy} onClick={()=>decide("APPROVED")}>Разрешить печать</button><button className="btn ghost" disabled={busy} onClick={()=>decide("DECLINED")}>Отклонить</button></>}
        <button className="btn ghost" onClick={()=>{open(null);setFile(null);setName("")}}>Новая работа</button></>:
        <><label className="field">Название<input value={name} maxLength={26} onChange={e=>setName(e.target.value)}/></label>
        {logged?<button type="button" className="btn primary" disabled={busy||(!file&&!draw)||!name.trim()} onClick={save}>{busy?"Проверяем…":"Отправить на проверку"}</button>:<a className="btn primary" href="#auth/login">Войти для сохранения</a>}</>}
      {error&&<p role="alert">{error}</p>}
      <p>Одна картина занимает одно место в альбоме независимо от числа рамок.</p>
    </section></aside></div>
    {logged&&<section className="panel"><h2>{review?"Проверка фото":"Мои фотографии"} {album&&!review&&(" · "+album.total+" / "+(album.limit??"∞"))}</h2>
      {staff&&<button className="btn ghost" onClick={()=>{queue(!review);go(0);open(null)}}>{review?"Мои фотографии":"Проверка фото"}</button>}
      <button className="btn ghost" onClick={()=>void reload()}>Обновить</button>
      {!review&&<button className="btn ghost" onClick={receive} disabled={busy}>Добавить по коду</button>}
      <div className="photo-album">{album?.photos.map(p=><button key={p.id} onClick={()=>select(p)}><img loading="lazy" src={"/api/v6/mapart/view/"+p.id} alt=""/><b>{p.title}</b><small>{p.cols} × {p.rows} · {statusLabel[p.status]}</small></button>)}</div>
      {page>0&&<button className="btn" onClick={()=>go(page-1)}>Назад</button>}
      {album?.more&&<button className="btn" onClick={()=>go(page+1)}>Дальше</button>}
    </section>}
  </div>;
}

function MapPage() {
  const map = window.CMBlueMap?.state?.() || {};
  const dimensions: [string, string][] = [
    ["overworld", "Обычный мир"],
    ["nether", "Незер"],
    ["end", "Энд"],
  ];
  const dimension = map.dimension || "overworld";

  return (
    <section className="cm-react-map-page" aria-labelledby="map-title">
      <header className="cm-react-map-header">
        <h1 id="map-title">Карта</h1>
        <div className="cm-react-map-service" aria-label="BlueMap">
          <img src={window.CM.asset("assets/img/brands/bluemap.webp")} alt="BlueMap" />
          <span>BlueMap</span>
        </div>
      </header>
      <p className="cm-react-map-note">На карте видны только места, где уже играли. Исследуйте мир — карта открывается вместе с вами.</p>
      <div className="cm-react-map-toolbar" role="toolbar" aria-label="Управление картой">
        <div className="cm-react-map-worlds" role="group" aria-label="Измерение">
          {dimensions.map(([id, name]) => (
            <button key={id} type="button" data-action="production-map-dimension" data-dimension={id} aria-pressed={dimension === id}>
              {name}
            </button>
          ))}
        </div>
        <button className="cm-react-map-fullscreen" type="button" data-action="v6-map-fullscreen" aria-label="Открыть карту на весь экран">На весь экран {iconMarkup("expand")}</button>
      </div>
      <div className="cm-react-map-stage production-map-stage" id="production-map-stage">
        {map.viewerUrl ? (
          <iframe className="production-map-frame" id="production-map-frame" src={map.viewerUrl} title={`BlueMap — ${dimensions.find(([id]) => id === dimension)?.[1] || "карта"}`} allow="fullscreen" referrerPolicy="same-origin" />
        ) : (
          <div className="cm-react-map-empty" role={map.error ? "alert" : "status"}>
            <img src={window.CM.asset("assets/img/brands/bluemap.webp")} alt="" />
            <p>{map.error ? "Карта сейчас недоступна." : map.loaded ? "Карта ещё не опубликована." : "Загрузка карты…"}</p>
            {map.error && <button className="btn" type="button" data-action="production-map-retry">Повторить</button>}
          </div>
        )}
      </div>
    </section>
  );
}

function RulesPage({ html }: { html: string }) {
  const page = (window.CM?.state?.pages || []).find((item: any) => item?.slug === "rules" && item?.published);
  const published = page?.published;
  if (!published || !window.CMDomain?.markdown) return <LegacyPage html={html} />;
  return (
    <article className="cm-react-rules">
      <h1>{published.title || "Правила"}</h1>
      <div className="prose" dangerouslySetInnerHTML={{ __html: window.CMDomain.markdown(published.body || "") }} />
      <a className="cm-react-rules-support" href="#faq">Вопросы и поддержка {iconMarkup("arrow-right")}</a>
    </article>
  );
}

function MinecraftLinkPage() {
  const { user, pending } = window.CMAccountLink?.state?.() || {};
  if (!user) return <section className="cm-link-flow"><h1>Войди в аккаунт</h1><a className="btn primary" href="#auth/login">Войти</a></section>;
  if (user.gameLinkVerified) {
    return <section className="cm-link-flow cm-link-complete"><p>Привязан к аккаунту Minecraft</p><h1>{user.minecraftName || user.name}</h1><a className="btn primary" href="#account">Открыть кабинет {iconMarkup("arrow-right")}</a></section>;
  }

  return (
    <section className="cm-link-flow" aria-labelledby="cm-link-title" data-link-panel>
      <div className="cm-link-progress" aria-label={pending ? "Шаг 2 из 2: код" : "Шаг 1 из 2: ник"}>
        <span className={pending ? "is-done" : "is-current"} aria-current={pending ? undefined : "step"}><b>01</b><small>Ник</small></span><i /><span className={pending ? "is-current" : ""} aria-current={pending ? "step" : undefined}><b>02</b><small>Код</small></span>
      </div>
      <span className="kicker">Привязка аккаунта</span>
      <h1 id="cm-link-title">{pending ? "Подтверди ник в игре" : "Укажи ник Minecraft"}</h1>
      {!pending ? (
        <>
          <p>Сначала войди на сервер под нужным ником. Сайт проверит игровую сессию и отправит одноразовый код в чат.</p>
          <form data-form="production-mc-code" className="cm-link-form">
            <label className="field">Ник, с которым ты вошёл на сервер<input name="name" type="text" required pattern="[A-Za-z0-9_]{3,16}" minLength={3} maxLength={16} autoComplete="off" autoCapitalize="none" spellCheck={false} /></label>
            <div className="form-error" role="alert" />
            <button className="btn primary" type="submit">Отправить код в чат {iconMarkup("arrow-right")}</button>
          </form>
          <p className="cm-link-note">Нужен активный вход на сервер. Один игровой профиль можно связать только с одним аккаунтом сайта.</p>
        </>
      ) : (
        <>
          <p>Код отправлен в игровой чат для <strong>{pending.name}</strong>. Не выходя с сервера, открой чат, скопируй код и введи его здесь.</p>
          <ol className="cm-link-steps"><li>Оставь Minecraft запущенным под этим ником.</li><li>Введи одноразовый код из чата. После проверки личный кабинет откроется автоматически.</li></ol>
          <form data-form="production-mc-confirm" className="cm-link-form">
            <label className="field">Одноразовый код<input name="code" type="text" required minLength={6} maxLength={12} autoComplete="one-time-code" autoCapitalize="characters" /></label>
            <div className="form-error" role="alert" />
            <button className="btn primary" type="submit">Подтвердить и открыть кабинет {iconMarkup("arrow-right")}</button>
          </form>
          <p className="cm-link-status" data-link-status role="status">Код действует до {pending.expiresAt ? new Date(pending.expiresAt).toLocaleTimeString("ru-RU", { hour: "2-digit", minute: "2-digit" }) : "через 5 минут"}. Проверяем привязку автоматически.</p>
          <button className="cm-link-restart" type="button" data-action="production-mc-restart">Изменить ник или запросить новый код</button>
        </>
      )}
    </section>
  );
}

function MinecraftLinkGate() {
  const { user } = window.CMAccountLink?.state?.() || {};
  return (
    <div className="cm-account-link-gate" data-link-gate>
      <header className="cm-link-gate-header" data-link-enter>
        <a href="#home" aria-label="На главную CopiMine"><img src={window.CM?.asset?.("assets/img/logo.webp") || "/assets/img/logo.webp"} alt="CopiMine" /></a>
        <div className="cm-link-gate-session"><span>Вошёл как <strong>{user?.name || ""}</strong></span><button type="button" className="cm-link-gate-logout" data-action="logout">{iconMarkup("log-out")}Выйти</button></div>
      </header>
      <main id="view" className="cm-link-gate-main" aria-label="Привязка Minecraft">
        <MinecraftLinkPage />
      </main>
    </div>
  );
}

function LegacyPage({ html }: { html: string }) {
  return <div dangerouslySetInnerHTML={{ __html: html }} />;
}

function restoreNavigationState(model: LegacyRouteModel) {
  const app = document.getElementById("app");
  app?.removeAttribute("aria-busy");
  window.CM?.mountRoute?.(model.page, model.tab);
  const mobileToggle = document.querySelector(".header-actions button[aria-label='Открыть меню']");
  mobileToggle?.classList.add("mobile-nav-toggle");
  const adminNav = document.querySelector<HTMLElement>(".v71-admin-nav");
  if (adminNav && model.page === "admin") adminNav.scrollTop = model.sideScroll;
  if (model.same) {
    const focus = model.focusId ? document.getElementById(model.focusId) as (HTMLElement & { setSelectionRange?: (start: number, end: number) => void }) | null : null;
    focus?.focus({ preventScroll: true });
    if (focus && typeof model.focusStart === "number") {
      try { focus.setSelectionRange?.(model.focusStart, model.focusStart); } catch { /* Non-text controls do not expose selections. */ }
    }
  } else window.scrollTo({ top: 0, behavior: "instant" });
}

function mountReactAnalytics(model: LegacyRouteModel) {
  const host = document.getElementById("cm-react-analytics-charts");
  if (host && model.analytics) {
    const analytics = model.analytics;
    void import("./charts").then(({ AdminAnalyticsCharts }) => {
      if (!host.isConnected || document.getElementById(host.id) !== host) return;
      renderEmbedded(host, <AdminAnalyticsCharts model={analytics} />);
    }).catch(() => {
      if (host.isConnected) host.textContent = "Графики аналитики не загрузились.";
    });
    return;
  }
  const liveHost = document.getElementById("cm-react-live-chart");
  if (liveHost) {
    const analytics: AnalyticsModel = { data: { live: { samples: model.serviceMetrics || [] } }, sub: "live" };
    void import("./charts").then(({ AdminAnalyticsCharts }) => {
      if (!liveHost.isConnected || document.getElementById(liveHost.id) !== liveHost) return;
      renderEmbedded(liveHost, <AdminAnalyticsCharts model={analytics} />);
    }).catch(() => {
      if (liveHost.isConnected) liveHost.textContent = "Графики аналитики не загрузились.";
    });
  }
}

function CopiMineApp({ model }: { model: LegacyRouteModel }) {
  const accountLinkUser = window.CMAccountLink?.state?.()?.user || window.CM?.me?.();
  const isAdmin = !!(window.CM6?.canAdmin?.() || window.CM6?.can?.("settings.manage"));
  const accountNeedsLink = !isAdmin && !!accountLinkUser && !accountLinkUser.gameLinkVerified && model.page === "account";
  const gateRoot = useRef<HTMLElement | null>(null);
  useLayoutEffect(() => {
    if (accountNeedsLink) {
      document.getElementById("app")?.removeAttribute("aria-busy");
      if (model.page !== "account" || model.tab !== "link") {
        window.CM?.navTo?.("account/link");
        return;
      }
      window.CM?.mountRoute?.("account", "link");
      const root = document.querySelector<HTMLElement>("[data-link-gate]");
      if (root && root !== gateRoot.current) {
        gateRoot.current = root;
        window.CMSiteMotion?.linkGate?.(root, document.documentElement.dataset.motion !== "off");
      }
      return;
    }
    gateRoot.current = null;
    restoreNavigationState(model);
    mountReactAnalytics(model);
  }, [model.revision, accountNeedsLink]);

  useEffect(() => {
    const root = document.getElementById("page-root");
    if (!root) return;
    root.classList.remove("cm-route-enter");
    void root.offsetWidth;
    root.classList.add("cm-route-enter");
    const timer = window.setTimeout(() => root.classList.remove("cm-route-enter"), 700);
    return () => window.clearTimeout(timer);
  }, [model.revision, model.page, model.tab]);

  if (accountNeedsLink) return <MinecraftLinkGate />;

  return (
    <>
      <div id="persistent-header" dangerouslySetInnerHTML={{ __html: model.header }} />
      {model.page==="admin"&&isAdmin&&<ServiceLinks admin />}
      <div id="page-root">
        {model.page === "admin"
          ? <LegacyPage html={model.html} />
          : <>
              <main id="view" className={model.page === "map" ? undefined : "container"}>
                {model.page==="account"&&window.CM?.me?.()&&<ServiceLinks key={window.CM.me().id} />}
                {model.page === "home" ? <HomePage />
                  : model.page === "map" ? <MapPage />
                  : model.page === "mapart" ? <MapArtPage />
                  : model.page === "rules" ? <RulesPage html={model.html} />
                  : model.page === "account" && model.tab === "link" ? <><LegacyPage html={model.html} /><MinecraftLinkPage /></>
                  : model.page === "account" ? <LegacyPage html={model.html} />
                  : <LegacyPage html={model.html} />}
              </main>
              {model.page !== "map" && <div className="container"><div dangerouslySetInnerHTML={{ __html: model.footer }} /></div>}
            </>}
      </div>
    </>
  );
}

let appRoot: Root | null = null;
let dockRoot: Root | null = null;
let embeddedRoots = new Map<HTMLElement, Root>();

// Повторный рендер (например, после догрузки библиотеки предметов) не должен
// создавать второй корень на том же контейнере — React тогда падает на removeChild.
function renderEmbedded(host: HTMLElement, node: React.ReactElement) {
  const existing = embeddedRoots.get(host);
  if (existing) { existing.render(node); return; }
  const root = createRoot(host);
  root.render(node);
  embeddedRoots.set(host, root);
}

export function mountCopiMineReact() {
  const app = document.getElementById("app");
  const dock = document.getElementById("dock-root");
  if (!app || !dock || appRoot) return;
  appRoot = createRoot(app);
  dockRoot = createRoot(dock);
  window.CopimineReactBridge = {
    render(model) {
      // Unmount only roots whose host is still in the document: the legacy HTML swap
      // detaches chart hosts first, and unmounting those throws removeChild.
      embeddedRoots.forEach((root, host) => { if (host.isConnected) root.unmount(); });
      embeddedRoots.clear();
      model.analytics = window.CMAnalyticsReactModel || null;
      model.serviceMetrics = window.CM?.state?.serviceMetrics || [];
      appRoot?.render(<CopiMineApp model={model} />);
      const accountUser = window.CMAccountLink?.state?.()?.user || window.CM?.me?.();
      dockRoot?.render(accountUser && !accountUser.gameLinkVerified ? null : <div dangerouslySetInnerHTML={{ __html: model.dock }} />);
    },
  };
}
