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

type Photo = {id:string; created_s?:number; received?:boolean; tiles?:string[]; title:string; cols:number; rows:number; status:string; reason:string};
type Album = {stats?:{waiting:number;samples:number;median_s:number|null}; photos:Photo[]; total:number; limit:number|null; more:boolean};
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
  const [filter,showOrders]=useState<"all"|"ready"|"done">("all");
  const [copied,mark]=useState("");
  const delivered=(o:Pickup)=>["DELIVERED","CLAIMED"].includes(o.status)||o.deliveryStatus==="DELIVERED";
  const orders=ledger?.orders.filter(o=>filter==="all"||(filter==="ready"?o.claimable:delivered(o)))??[];
  const readyCount=ledger?.orders.filter(o=>o.claimable).length||0;
  const isManager=["admin","owner"].includes(window.CM6?.sessionUser?.role||window.CM?.me?.()?.role);
  return <div className="service-links">
    <nav className="civic-links service-nav" aria-label="Сервисы сервера">
      {!admin&&<button type="button" aria-expanded={panel==="orders"} onClick={()=>toggle("orders")}><i aria-hidden="true">АР</i>Банк и выдача</button>}
      {(!admin||window.CM6?.can?.("content.manage"))&&<a href={admin?"#admin/mapart":"#mapart"}><i aria-hidden="true">▧</i>{admin?"Проверить фото":"Мои фотографии"}</a>}
      <button type="button" aria-expanded={panel==="elections"} onClick={()=>toggle("elections")}><i aria-hidden="true">§</i>Выборы и законы</button>
      {admin?<>{isManager&&<a href="/admin/elections">Комиссия</a>}{(isManager||window.CM6?.can?.("tickets.manage"))&&<a href="/admin/support">Обращения</a>}{(isManager||window.CM6?.can?.("economy.manage"))&&<a href="/admin/cm">История CM</a>}</>:
       <><a href="/support"><i aria-hidden="true">?</i>Мои обращения</a><a href="/play"><i aria-hidden="true">↓</i>Мод для игры</a></>}
    </nav>
    {panel&&<section className="panel cm-cabinet" aria-live="polite">
      <div className="civic-links"><h2>{panel==="orders"?"Счёт и покупки за АР":"Реестр выборов"}</h2>
      <button type="button" onClick={()=>refresh(s=>s+1)}>Обновить</button>
      <button type="button" onClick={()=>toggle("")}>Свернуть</button></div>
      {error?<p role="alert">{error}</p>:ledger&&panel==="orders"?<>
        <div className="ledger-stats"><div><small>На счёте</small><h3>{fmt(ledger.balance)}</h3></div>
          <div><small>Готово к выдаче в лавке</small><h3>{readyCount}</h3></div>
          <nav className="civic-links"><a href="#account/transfers">Переводы</a><a href="#shop">Магазин</a></nav>
        </div>
        {ledger.walletStatus==="FROZEN"&&<p role="alert">Счёт заморожен. Свяжитесь с поддержкой.</p>}
        {readyCount>0&&<p>Освободите место в инвентаре и откройте лавку в игре, чтобы забрать покупку.</p>}
        <div className="civic-links order-filters">
          {(["all","ready","done"] as const).map((key,i)=><button key={key} aria-pressed={filter===key} onClick={()=>showOrders(key)}>{["Все покупки","Можно забрать","Выдано"][i]}</button>)}
        </div>
        {!orders.length&&<p>{ledger.orders.length?"В этой категории нет заказов.":"Покупок за АР пока нет."}</p>}
        {orders.map(o=><details key={o.id}><summary><b>{window.CM?.item?.(o.itemId)?.name||o.itemId}</b> · {fmt(o.total)} · {o.claimable?"Можно забрать":
          delivered(o)?"Выдано":o.status==="REFUNDED"?"Возврат":"На сверке"}</summary>
          <p>Номер заказа <code>{o.id}</code></p>
          <button className="btn small ghost" onClick={async()=>{try{await navigator.clipboard.writeText(o.id);mark(o.id)}catch{mark("error")}}}>{copied===o.id?"Скопировано":"Скопировать номер"}</button>
          {copied==="error"&&<p>Выделите номер заказа и скопируйте вручную.</p>}</details>)}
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

// The site bridge enables only inputs explicitly connected to the moderated upload endpoint.
async function pictureFile(file:File):Promise<File>{
  if(file.size>16*1024*1024)throw Error("Файл больше 16 МБ. Уменьшите его и повторите.");
  if(!/^(image\/(png|jpeg|webp))$/.test(file.type)&&!(!file.type&&/\.(jpe?g|png|webp)$/i.test(file.name)))
    throw Error("Выберите изображение PNG, JPEG или WebP.");
  const source=new Image();
  const url=URL.createObjectURL(file);
  try{
    source.src=url;
    try{await source.decode()}catch{throw Error("Файл не читается. Попробуйте другое изображение.")}
    if(!source.naturalWidth||source.naturalWidth*source.naturalHeight>40000000)
      throw Error("Уменьшите фотографию до 40 мегапикселей.");
    const scale=Math.min(1,2048/Math.max(source.naturalWidth,source.naturalHeight));
    if(scale===1&&file.size<=1048576&&["image/png","image/jpeg"].includes(file.type))return file;
    const c=document.createElement("canvas");
    c.width=Math.max(1,Math.round(source.naturalWidth*scale));
    c.height=Math.max(1,Math.round(source.naturalHeight*scale));
    const ctx=c.getContext("2d")!;
    ctx.fillStyle="#202220";ctx.fillRect(0,0,c.width,c.height);ctx.drawImage(source,0,0,c.width,c.height);
    for(const quality of [.91,.78,.62,.44,.28]){
      const b=await new Promise<Blob|null>(resolve=>c.toBlob(resolve,"image/jpeg",quality));
      if(b&&b.size<=1048576)return new File([b],file.name.replace(/\.[^.]*$/,"")+".jpg",{type:"image/jpeg"});
    }
    throw Error("Не удалось уместить фото в 1 МБ. Уменьшите размер файла.");
  }finally{URL.revokeObjectURL(url)}
}

const nameHint="От 1 до 26 символов. Русские и латинские буквы, цифры, пробел, дефис и подчёркивание.";
function validatePhotoName(value:string){
  const title=value.normalize("NFC").replace(/^ +| +$/g,"");
  return /^[A-Za-zА-Яа-яЁё0-9 _-]{1,26}$/.test(title)&&/[A-Za-zА-Яа-яЁё0-9]/.test(title)?title:"";
}

function reviewTime(seconds:number){
  if(seconds<60)return Math.max(1,seconds)+" сек.";
  if(seconds<3600)return Math.round(seconds/60)+" мин.";
  if(seconds<86400)return Math.floor(seconds/3600)+" ч. "+Math.floor(seconds%3600/60)+" мин.";
  return Math.floor(seconds/86400)+" дн. "+Math.floor(seconds%86400/3600)+" ч.";
}

function ReviewInfo({stats,created}:{stats?:Album["stats"];created?:number}){
  const stamp=created?new Date(created*1000).toLocaleString("ru-RU",{day:"numeric",month:"short",hour:"2-digit",minute:"2-digit"}):"";
  return <div className="review-info">
    <strong>{stamp?"Отправлено "+stamp:"Проверка вручную"}</strong>
    {stats&&<span>Сейчас в очереди работ — {stats.waiting}.</span>}
    {stats?.samples&&stats.median_s!=null?<span>{stats.samples===1?"Последнюю работу проверили за ":"Медианное время проверки за последние 30 дней — "}{reviewTime(stats.median_s)}.</span>:null}
    <span>{created?"Статус обновляется каждые 30 секунд. Можно закрыть страницу и вернуться в альбом.":"Точный срок зависит от того, когда администратор будет онлайн."}</span>
  </div>
}

function MapArtPage({moderation=false}:{moderation?:boolean}) {
  const logged=!!window.CM?.me?.();
  const staff=!!window.CM6?.can?.("content.manage");
  const [file,setFile]=useState<File|null>(null);
  const [name,setName]=useState("");
  const [cols,W]=useState(3), [rows,H]=useState(2);
  const [draw,setDraw]=useState(false), [ink,color]=useState("#5cd0bd");
  const [review,queue]=useState(staff&&(moderation||location.hash==='#mapart/review')), [page,go]=useState(0);
  const [busy,wait]=useState(false), [error,alert]=useState(""), [note,tell]=useState("");
  const [album,load]=useState<Album|null>(null), [focus,open]=useState<Photo|null>(null);
  const [cell,point]=useState(0),[hover,peek]=useState<number|null>(null);
  const [invite,setInvite]=useState("");
  const [drag,dragging]=useState(false),[reading,prepare]=useState(false);
  const [decision,ask]=useState(""),[reason,explain]=useState("");
  const [code,typeCode]=useState(""),[importing,importPanel]=useState(false);
  const [pinned,pin]=useState<number|null>(null);
  const [manual,setManual]=useState(false);
  const validName=validatePhotoName(name);
  const shown=hover??pinned;
  useEffect(()=>{pin(null);peek(null);setManual(false)},[cols,rows,focus?.id,file,draw]);
  const [grid,toggleGrid]=useState(true);
  const stage=useRef<HTMLCanvasElement>(null), edit=useRef<HTMLCanvasElement>(null);
  const picker=useRef<HTMLInputElement>(null), serial=useRef(0), galleryTicket=useRef(0);
  const holder=useRef<HTMLDivElement>(null);
  useEffect(()=>{ask("");explain("");setInvite("");point(0);peek(null)},[focus?.id]);
  const reload=async()=>{
    const ticket=++galleryTicket.current;
    try{
      const data:Album=await window.CM6!.request("/mapart/gallery?page="+page+"&review="+review);
      if(ticket!==galleryTicket.current)return;
      if(page>0&&!data.photos.length){go(page-1);return}
      load(data);
      if(review)setFocusFromQueue(data);
      else open(prev=>data.photos.find(x=>x.id===prev?.id)??prev);
    }catch(e:any){if(ticket===galleryTicket.current)alert(e.message)}
  };
  const setFocusFromQueue=(data:Album)=>{
    const next=data.photos.find(x=>focus?.id===x.id)??data.photos[0];
    if(next)select(next,false);else open(null);
  };
  useEffect(()=>{
    load(null);
    if(logged)void reload();
    return ()=>{++galleryTicket.current};
  },[logged,page,review]);
  useEffect(()=>{
    if(focus?.status==="APPROVED"||focus?.status==="DECLINED")tell("");
  },[focus?.status]);
  const pending=focus?.status==="PENDING"||album?.photos.some(p=>p.status==="PENDING");
  useEffect(()=>{
    if(!logged||review||!pending||busy)return;
    const update=()=>{if(!document.hidden)void reload()};
    const timer=window.setInterval(update,30000);
    document.addEventListener("visibilitychange",update);
    return ()=>{clearInterval(timer);document.removeEventListener("visibilitychange",update)};
  },[logged,review,pending,page,busy]);
  const empty=!file&&!focus&&!draw;
  const pick=async(f?:File)=>{
    if(!f||busy||review)return;
    if(draw&&marked.current&&!confirm("Заменить рисунок фотографией?"))return;
    const request=++serial.current;
    alert("");tell("");prepare(true);
    try{
      const picture=await pictureFile(f);
      if(request!==serial.current)return;
      setFile(picture);setName(f.name.replace(/\.[^.]*$/,"").normalize("NFC").replace(/[^A-Za-zА-Яа-яЁё0-9 _-]+/g," ").trim().slice(0,26));
      open(null);setDraw(false);point(0);toggleGrid(true);
      if(picture!==f)tell("Подготовлена уменьшенная копия. Оригинал сохранён на устройстве.");
    }catch(e:any){if(request===serial.current)alert(e.message)}
    finally{if(request===serial.current)prepare(false)}
  };
  useEffect(()=>{
    if(review)return;
    const files=(e:DragEvent)=>e.dataTransfer?.types.includes("Files");
    const over=(e:DragEvent)=>{
      if(!files(e))return;
      e.preventDefault();e.dataTransfer!.dropEffect=busy?"none":"copy";dragging(!busy);
    };
    const leave=(e:DragEvent)=>{if(!e.relatedTarget)dragging(false)};
    const drop=(e:DragEvent)=>{
      dragging(false);
      if(!files(e))return;
      e.preventDefault();
      if(e.dataTransfer!.files.length!==1){alert("Перетащите одну картинку за раз.");return}
      void pick(e.dataTransfer!.files[0]);
    };
    const paste=(e:ClipboardEvent)=>{
      const pic=e.clipboardData?.files[0];
      if(pic?.type.startsWith("image/")){e.preventDefault();void pick(pic)}
    };
    window.addEventListener("dragover",over);
    window.addEventListener("dragleave",leave);
    window.addEventListener("drop",drop);
    window.addEventListener("paste",paste);
    return ()=>{
      window.removeEventListener("dragover",over);window.removeEventListener("dragleave",leave);
      window.removeEventListener("drop",drop);window.removeEventListener("paste",paste);
    };
  },[review,busy,draw]);
  const [previewOK,ready]=useState(false), marked=useRef(false);
  useEffect(()=>{
    point(0);
    ready(false);
    const ctx=stage.current?.getContext("2d");if(!ctx)return;
    const w=cols*128,h=rows*128;
    ctx.fillStyle="#202220";ctx.fillRect(0,0,w,h);
    if(draw||(!file&&!focus))return;
    const img=new Image(),url=focus?"/api/v6/mapart/view/"+focus.id:URL.createObjectURL(file!);
    img.onload=()=>{
      if(img.naturalWidth>2048||img.naturalHeight>2048){alert("Уменьшите изображение до 2048 пикселей на сторону.");return}
      ctx.drawImage(img,0,0,w,h);
      if(focus){ready(true);return}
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
      ctx.putImageData(frame,0,0);ready(true);
    };
    img.onerror=()=>alert("Не удалось открыть фото.");img.src=url;
    return ()=>{img.onload=null;img.onerror=null;if(!focus)URL.revokeObjectURL(url)};
  },[file,focus?.id,cols,rows,draw]);
  const reset=()=>{
    ++serial.current;prepare(false);open(null);setFile(null);setDraw(false);setName("");point(0);peek(null);alert("");tell("");
  };
  const change=(x:number,y:number)=>{
    if(draw&&marked.current&&!confirm("Изменить размер и очистить рисунок?"))return;
    if(x===cols&&y===rows)return;
    marked.current=false;W(x);H(y);point(0);peek(null);
  };
  const work=async(fn:()=>Promise<void>)=>{
    if(busy||reading)return;
    wait(true);alert("");tell("");
    try{await fn()}catch(e:any){alert(e.message)}finally{wait(false)}
  };
  const save=()=>work(async()=>{
    if(!validName)throw Error(nameHint);
    const image=draw?edit.current!.toDataURL("image/png").split(",")[1]:await fileBase64(file!);
    const saved=await window.CM6!.request("/mapart/image",{method:"POST",body:{name:validName,width:cols,height:rows,image}});
    reset();go(0);
    if(!saved.replay){setName(validName);open({id:saved.id,title:validName,cols,rows,status:"PENDING",reason:"",created_s:Math.floor(Date.now()/1000)})}
    tell(saved.replay?"Эта работа уже есть в альбоме.":"Работа отправлена на проверку.");
    if(!page)await reload();
  });
  const receive=()=>work(async()=>{
    const result=await window.CM6!.request("/mapart/import",{method:"POST",body:{code:code.trim()}});
    typeCode("");importPanel(false);go(0);
    tell(result.replay?"Уже есть в вашем альбоме.":"Работа добавлена в альбом.");
    if(!page)await reload();
  });
  const select=(x:Photo,scroll=true)=>{
    reset();W(x.cols);H(x.rows);setName(x.title);open(x);toggleGrid(true);
    if(scroll)holder.current?.scrollIntoView({block:"start"});
  };
  const decide=()=>work(async()=>{
    await window.CM6!.request("/mapart/review/"+focus!.id,{method:"POST",body:{decision,reason:reason.trim()}});
    ask("");explain("");open(null);load(null);
    await reload();
  });
  const copy=(value:string)=>work(async()=>{
    try{await navigator.clipboard.writeText(value);tell("Скопировано.")}
    catch{setManual(true);alert("Выделите текст в поле и скопируйте вручную.")}
  });
  const locked=busy||reading;
  const count=rows*cols;
  const label=(i:number)=>(focus?.title||validName||"Фото")+" · Р"+(1+Math.floor(i/cols))+" К"+(1+i%cols);
  const paint=(e:React.PointerEvent<HTMLCanvasElement>)=>{
    const canvas=e.currentTarget,rect=canvas.getBoundingClientRect(),ctx=canvas.getContext("2d")!;
    const x=(e.clientX-rect.left)*canvas.width/rect.width,y=(e.clientY-rect.top)*canvas.height/rect.height;
    if(e.type==="pointerdown"){marked.current=true;canvas.setPointerCapture(e.pointerId);ctx.beginPath();ctx.moveTo(x,y)}
    if(!canvas.hasPointerCapture(e.pointerId))return;
    ctx.lineWidth=7;ctx.lineCap="round";ctx.strokeStyle=ink;ctx.lineTo(x+.01,y);ctx.stroke();
    if(e.type==="pointerup")canvas.releasePointerCapture(e.pointerId);
  };
  const choose=()=>picker.current?.click();
  const canDecide=["admin","owner"].includes(window.CM6?.sessionUser?.role||window.CM?.me?.()?.role);
  return <div ref={holder} className={"cm-mapart-page studio"+(drag?" is-drag":"")}>
    <header className="studio-title">
      <div><h1>{review?"Проверка фотокарт":"Фотокарты"}</h1>
        <p>{review?"Проверьте всю картину перед выдачей карт.":"Выберите фото, задайте размер и отправьте на проверку. После одобрения заберите всю картину одной командой."}</p></div>
      {logged&&<div className="tools">
        {staff&&!moderation&&<button disabled={locked} onClick={()=>{reset();queue(!review);go(0)}}>{review?"Мой альбом":"Модерация"}</button>}
        {!review&&<button disabled={locked} aria-expanded={importing} onClick={()=>importPanel(!importing)}>Добавить по коду</button>}
        {review&&<button disabled={locked} onClick={()=>{alert("");void reload()}}>Обновить</button>}
      </div>}
    </header>
    {importing&&!review&&<form className="tools panel" onSubmit={e=>{e.preventDefault();receive()}}>
      <input aria-label="Код приглашения" placeholder="Код из альбома друга" value={code} onChange={e=>typeCode(e.target.value)} required/>
      <button className="btn primary" disabled={locked||!code.trim()}>Добавить в альбом</button>
    </form>}
    {error&&<div role="alert">{error}</div>}
    {note&&<div role="status">{note}</div>}
    {review&&!focus?<section className="panel">{album?"Все работы проверены.":error?"Очередь недоступна.":"Загружаем очередь…"}</section>:
    <div className="studio-grid">
      <section className="panel studio-work">
        <div className="tools">
          {!review&&<>
            <input ref={picker} type="file" data-cm-upload="mapart" accept="image/png,image/jpeg,image/webp" hidden
              onChange={e=>{void pick(e.currentTarget.files?.[0]);e.currentTarget.value=""}}/>
            {!focus?<><button disabled={locked} aria-pressed={!draw} onClick={()=>draw?reset():choose()}>Фото</button>
              <button disabled={locked} aria-pressed={draw} onClick={()=>{if(!draw){reset();marked.current=false;setDraw(true);setName("Рисунок")}}}>Нарисовать</button>
              {draw&&<><input aria-label="Цвет кисти" type="color" value={ink} onChange={e=>color(e.target.value)}/>
                <button disabled={locked} onClick={()=>{const c=edit.current!;c.getContext("2d")!.clearRect(0,0,c.width,c.height);marked.current=false}}>Очистить</button></>}
              {file&&<><button disabled={locked} onClick={choose}>Заменить</button><button disabled={locked} onClick={reset}>Убрать</button></>}</>:
              <button disabled={locked} onClick={reset}>+ Новая работа</button>}
          </>}
          {focus&&<b className="work-name">{focus.title}</b>}
          <small>{128*cols} × {128*rows} пикс.</small>
        </div>
        <div className={"studio-canvas"+(empty?" blank":" photo-wall")}>
          {empty?<button type="button" className="drop-photo" disabled={locked} onClick={choose} aria-label="Выбрать фото">
            <svg aria-hidden="true" viewBox="0 0 42 34" width="92" height="76" shapeRendering="crispEdges">
              <path fill="#865432" d="M1 3h40v30H1z"/><path fill="#e1aa60" d="M1 1h40v30H1z"/><path fill="#523519" d="M3 3h36v26H3z"/>
              <path fill="#619ebe" d="M4 4h34v24H4z"/><path fill="#ffe59a" d="M28 7h6v6h-6z"/>
              <path fill="#cedfe1" d="M4 9h6V7h5v2h3v2H4z"/>
              <path fill="#365670" d="M4 23h3v-4h4v-3h3v-3h5v3h3v4h3v4h13v4H4z"/>
              <path fill="#eff3ed" d="M11 16h3v-3h5v3h3v3h-5v-2h-2v2h-4z"/>
              <path fill="#3c8552" d="M4 21h6v2h6v2h7v-4h4v-3h5v-2h6v12H4z"/>
              <path fill="#95ce5a" d="M4 24h7v2h11v-2h7v-3h9v7H4z"/>
            </svg>
            <strong>{reading?"Готовим фото…":"Перетащите фото сюда"}</strong>
            <span>PNG, JPEG или WebP до 16 МБ</span>
            <span className="btn primary">Выбрать фото</span>
          </button>:<div className="cm-print-wall-frame" style={{aspectRatio:cols+"/"+rows,width:"min(100%,"+440*cols/rows+"px)"}}>
            <canvas ref={stage} hidden={draw} width={cols*128} height={rows*128}/>
            {draw?<canvas style={{touchAction:"none",background:"#202220"}} ref={edit} width={cols*128} height={rows*128} onPointerDown={paint} onPointerMove={paint} onPointerUp={paint}/>:
            <div className={"photo-tiles"+(grid?"":" no-lines")} onPointerLeave={()=>peek(null)} style={{gridTemplateColumns:"repeat("+cols+",1fr)",gridTemplateRows:"repeat("+rows+",1fr)"}}>
              {Array.from({length:count},(_,i)=><button type="button" aria-label={label(i)} key={i}
                onClick={e=>{e.preventDefault();e.stopPropagation();point(i);peek(null);pin(pinned===i?null:i);tell("")}}
                onKeyDown={e=>{if(e.key==="Escape"){pin(null);peek(null)}}}
                onFocus={e=>{if(e.currentTarget.matches(":focus-visible"))peek(i)}}
                onBlur={()=>peek(null)} onPointerEnter={e=>{if(e.pointerType!=="touch")peek(i)}} aria-pressed={i===cell}/>)}
            </div>}
          </div>}
          {!empty&&!draw&&shown!==null&&<div role="status" className={"tile-callout "+(Math.floor(shown/cols)<rows/2?"below":"above")}>
            <strong>{label(shown)}</strong>
            <span>Ряд {1+Math.floor(shown/cols)} · Столбец {1+shown%cols}</span>
          </div>}
          {drag&&<div className="drag-message">Отпустите фото здесь</div>}
        </div>
        <footer className="tools">
          <span>{empty?"Можно вставить фото из буфера обмена":draw?"Рисуйте мышью или пальцем":pinned!==null?"Нажмите на выбранную карту ещё раз, чтобы скрыть имя.":"Нажмите на фрагмент, чтобы увидеть его имя в игре."}</span>
          {!draw&&!empty&&<button aria-pressed={grid} onClick={()=>toggleGrid(!grid)}>Сетка</button>}
        </footer>
      </section>
      <aside className="panel studio-options">
        <h2>{focus?review?"Решение по работе":"Моя картина":"Настройки картины"}</h2>
        {!focus&&<>
          <label className="picture-name">Название в игре
            <input value={name} placeholder="Например, Дом у озера" maxLength={26} onChange={e=>setName(e.target.value)}
              disabled={locked} aria-invalid={!!name&&!validName} aria-describedby="photo-name-help" />
            <span id="photo-name-help" className={name&&!validName?"name-invalid":""}>
              {name&&!validName?nameHint:(!empty&&!name?"Введите название, чтобы отправить картину.":name.length+" / 26")}
            </span>
          </label>
          <div className="size-caption">Размер в картах <span>ширина × высота</span></div>
          <div className="studio-presets tools">{[[1,1],[2,2],[3,2],[4,3]].map(([x,y])=><button key={x+":"+y} disabled={locked} aria-pressed={cols===x&&rows===y} onClick={()=>change(x,y)}>{x} × {y}</button>)}</div>
          <div className="studio-size">{[cols,rows].map((n,i)=><label key={i}>{i?"Ряды":"Колонки"}
            <select disabled={locked} value={n} onChange={e=>i?change(cols,+e.target.value):change(+e.target.value,rows)}>
              {Array.from({length:16},(_,j)=><option key={j} value={j+1}>{j+1}</option>)}
            </select></label>)}</div>
        </>}
        <div className="print-cost" aria-live="polite">
          <div className="cost-total"><span>Пустые карты</span><strong>{count}</strong></div>
          <div className="cost-detail"><span>Размер {cols} × {rows}</span><span>Рамки для стены × {count}</span></div>
          <small>{count>36?"Положите в инвентарь пустые мешки — "+Math.ceil(count/64)+" шт. В один помещается до 64 карт.":"Для готовых карт нужно ячеек — "+count+". Освободившиеся после списания ячейки тоже подходят."}</small>
        </div>
        {focus?<><b className={"photo-state "+focus.status}>{statusLabel[focus.status]}</b>
          {focus.status==="PENDING"&&!review&&<ReviewInfo stats={album?.stats} created={focus.created_s}/>}{focus.reason&&<p>{focus.reason}</p>}
          {focus.status==="APPROVED"&&!review&&<>
            <div className="print-guide">
              <strong>Вся картина одной командой</strong>
              <p>Положите обычные пустые карты в инвентарь и вставьте команду в чат игры. Сервер обменяет их на все части картины. Если не хватит карт или места, ничего не спишется.</p>
              <small>Повторная печать стоит столько же. Рамки остаются у вас.</small>
            </div>
            <div className="chosen-fragment">
              <button type="button" className="btn primary" disabled={locked} onClick={()=>copy("/cmphoto "+focus.id)}>Скопировать команду для всей картины</button>
              <button type="button" className="show-command" aria-expanded={manual} onClick={()=>setManual(!manual)}>{manual?"Скрыть команду":"Показать команду"}</button>
              {manual&&<input aria-label="Команда печати" readOnly onFocus={e=>e.target.select()} value={"/cmphoto "+focus.id}/>}
            </div>
            {focus.received?<small>Получено по приглашению. Поделиться может автор.</small>:invite?<><label>Код для друзей на 24 часа<input readOnly onFocus={e=>e.target.select()} value={invite}/></label>
              <button className="btn ghost" onClick={()=>copy(invite)}>Скопировать код</button></>:
              <button className="btn ghost" disabled={locked} onClick={()=>work(async()=>{
                if(confirm("Любой с кодом сможет сохранить всю работу. Новый код отменит предыдущий.")){
                  const data=await window.CM6!.request("/mapart/share/"+focus.id,{method:"POST",body:{}});
                  setInvite(data.code);
                }
              })}>Поделиться работой</button>}
          </>}
          {review&&focus.status==="PENDING"&&(canDecide?decision?<div className="decision">
            <p>{decision==="APPROVED"?"Игрок сможет напечатать все карты и поделиться работой.":"Игрок увидит причину отказа. Печать всех карт будет запрещена."}</p>
            {decision==="DECLINED"&&<label>Причина отказа<textarea maxLength={180} value={reason} onChange={e=>explain(e.target.value)}/></label>}
            <button className="btn primary" disabled={locked||!previewOK||(decision==="DECLINED"&&!reason.trim())} onClick={decide}>Подтвердить решение</button>
            <button className="btn ghost" disabled={locked} onClick={()=>{ask("");explain("")}}>Отмена</button>
          </div>:<>
            <button className="btn primary" disabled={locked||!previewOK} onClick={()=>ask("APPROVED")}>Разрешить печать</button>
            <button className="btn ghost" disabled={locked||!previewOK} onClick={()=>ask("DECLINED")}>Отклонить</button>
          </>:<small>Решение принимает администратор.</small>)}
        </>:<>
          {logged?<button className="btn primary" disabled={locked||empty||!validName||(!draw&&!previewOK)} onClick={save}>{busy?"Отправляем…":"Отправить на проверку"}</button>:<a className="btn primary" href="#auth/login">Войти для сохранения</a>}
          {logged?<ReviewInfo stats={album?.stats}/>:<small>Администратор проверяет фото вручную. Войдите, чтобы увидеть очередь и время проверки.</small>}
        </>}
      </aside>
    </div>}
    {logged&&<section className="panel studio-album">
      <div className="tools"><h2>{review?"Очередь":"Мои фотографии"}</h2>
        {album&&!review&&<span>{album.total} / {album.limit??"∞"}</span>}
        {!review&&<button disabled={locked} onClick={()=>{alert("");void reload()}}>Обновить</button>}
      </div>
      {album&&!album.photos.length&&<p>{review?"Нет новых заявок.":"Здесь появятся ваши сохранённые картины."}</p>}
      <div className="photo-album">{album?.photos.map(p=><button type="button" key={p.id} disabled={locked} aria-pressed={focus?.id===p.id} onClick={e=>{e.preventDefault();e.stopPropagation();select(p)}}><img loading="lazy" src={"/api/v6/mapart/view/"+p.id} alt=""/><b>{p.title}</b><small>{p.cols} × {p.rows}{p.received?" · От друга":""}</small><span className={"photo-state "+p.status}>{statusLabel[p.status]}</span></button>)}</div>
      <div className="tools">{page>0&&<button disabled={locked} onClick={()=>{if(focus)reset();go(page-1)}}>Назад</button>}
      {album?.more&&<button disabled={locked} onClick={()=>{if(focus)reset();go(page+1)}}>Дальше</button>}</div>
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

const staffRights:Record<string,string>={
  overview:"players.view",statistics:"analytics.read",players:"players.view",requests:"tickets.manage",
  moderation:"players.moderate",recovery:"recovery.manage",shop:"catalog.manage",finance:"logs.view",
  world:"map.view",mapart:"content.manage",narcotics:"catalog.manage",monitor:"server.monitor",
  releases:"release.manage",audit:"logs.view",admins:"accounts.manage",content:"content.manage",
  settings:"settings.manage",system:"server.manage"
};

function canOpen(section:string){
  const permission=staffRights[section];
  return !!permission && !!window.CM6?.can?.(permission);
}

function StaffSummary(){
  const state=window.CM?.state??{};
  const [waiting,setWaiting]=useState<number>();
  useEffect(()=>{
    if(!canOpen("mapart"))return;
    let active=true;
    const update=async()=>{
      if(document.hidden)return;
      try{
        const data:Album=await window.CM6!.request("/mapart/gallery?review=true&page=0");
        if(active)setWaiting(data.stats?.waiting);
      }catch{if(active)setWaiting(undefined)}
    };
    void update();
    const timer=setInterval(update,60000);
    document.addEventListener("visibilitychange",update);
    return ()=>{active=false;clearInterval(timer);document.removeEventListener("visibilitychange",update)};
  },[]);
  const pending=(list:any[],statuses:string[])=>Array.isArray(list)?
    list.filter(x=>statuses.includes(String(x.status).toLowerCase())).length:"—";
  return <nav className="staff-summary" aria-label="Требуют внимания">
    {canOpen("requests")&&<a href="#admin/requests"><span>Новые обращения</span><strong>{pending(state.tickets,["open","new"])}</strong></a>}
    {canOpen("mapart")&&<a href="#admin/mapart"><span>Фото на проверке</span><strong>{waiting??"—"}</strong></a>}
    {canOpen("finance")&&<a href="#admin/finance?sub=orders"><span>Заказы в очереди</span><strong>{pending(state.orders,["queued"])}</strong></a>}
  </nav>;
}

function SectionFinder({nav}:{nav:HTMLElement}){
  const [query,filter]=useState("");
  const input=useRef<HTMLInputElement>(null);
  const links=Array.from(nav.querySelectorAll<HTMLAnchorElement>(".v71-nav-group a[href]"));
  const text=query.trim().toLocaleLowerCase("ru");
  const matches=links.filter(link=>[link.title,link.textContent,link.closest("section")?.querySelector("button")?.textContent].join(" ").toLocaleLowerCase("ru").includes(text));
  useLayoutEffect(()=>{
    nav.classList.toggle("filter-active",!!text);
    links.forEach(a=>a.classList.toggle("filter-hide",!!text&&!matches.includes(a)));
    nav.querySelectorAll(".v71-nav-group").forEach(group=>group.classList.toggle("filter-hide",!!text&&!matches.some(a=>group.contains(a))));
    if(text)nav.scrollTop=0;
  },[text,nav]);
  return <div className="section-finder">
    <input type="search" ref={input} placeholder="Найти раздел" aria-label="Поиск по разделам" value={query} onChange={e=>filter(e.target.value)}
      onKeyDown={e=>{if(e.key==="Escape")filter("");if(e.key==="Enter"&&text&&matches.length===1){e.preventDefault();matches[0].click()}}}/>
    {text&&!matches.length&&<small role="status">Таких разделов нет</small>}
  </div>
}

function AccountWorkspace({model,admin=false}:{model:LegacyRouteModel;admin?:boolean}){
  const root=useRef<HTMLDivElement>(null);
  const [hosts,mount]=useState<{services?:HTMLElement;review?:HTMLElement;search?:HTMLElement;nav?:HTMLElement}>({});
  useLayoutEffect(()=>{
    const node=root.current!;
    node.innerHTML=model.html;
    const services=document.createElement("div");
    const nav=node.querySelector<HTMLElement>(".v71-admin-nav");
    const tabs=node.querySelector(".v71-tabs");
    if(!admin){
      if(tabs)tabs.after(services);else node.prepend(services);
      mount({services});
      return;
    }
    const section=node.querySelector<HTMLElement>("[data-admin-section]");
    const sectionId=section?.dataset.adminSection;
    if(sectionId&&!canOpen(sectionId)){
      const message=document.createElement("div");
      message.className="staff-denied";
      message.textContent="У вашей роли нет доступа к этому разделу. ";
      const link=document.createElement("a");
      link.href="#admin/overview";link.textContent="Вернуться к обзору";
      message.append(link);section!.replaceChildren(message);
    }
    nav?.querySelectorAll<HTMLAnchorElement>('.v71-nav-group a[href^="#admin/"]').forEach(a=>{
      const key=a.hash.split("/")[1]?.split("?")[0];
      if(!canOpen(key))a.remove();
    });
    nav?.querySelectorAll(".v71-nav-group").forEach(group=>{if(!group.querySelector("a[href]"))group.remove()});
    const search=document.createElement("div");
    nav?.before(search);
    const review=node.querySelector<HTMLElement>("[data-mapart-admin]");
    const heading=node.querySelector(".v71-admin-heading");
    if(review&&window.CM6?.can?.("content.manage")){
      review.removeAttribute("data-mapart-admin");
      heading?.remove();
      const crumb=node.querySelector(".breadcrumb strong");
      if(crumb)crumb.textContent="Фотокарты";
    }
    if(heading&&["overview","dashboard",""].includes(node.querySelector<HTMLElement>("[data-admin-section]")?.dataset.adminSection??model.tab))heading.after(services);
    const item=nav?.querySelector<HTMLAnchorElement>('a[href="#admin/mapart"]');
    if(item&&window.CM6?.can?.("content.manage")){
      item.title="Фотокарты и модерация";
      const label=item.querySelector("span");
      if(label)label.textContent="Фотокарты";
    }
    mount({services:node.contains(services)?services:undefined,review:review&&!review.hasAttribute("data-mapart-admin")?review:undefined,
      nav:nav||undefined,search:nav?search:undefined});
  },[model.revision,admin]);
  return <>
    <div ref={root} className={admin?"staff-space":"player-space"}/>
    {hosts.nav&&hosts.search&&createPortal(<SectionFinder nav={hosts.nav}/>,hosts.search)}
    {hosts.review&&createPortal(<MapArtPage moderation/>,hosts.review)}
    {hosts.services&&createPortal(<>{admin&&<StaffSummary/>}<ServiceLinks admin={admin}/></>,hosts.services)}
  </>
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
      <div id="page-root">
        {model.page === "admin"
          ? isAdmin ? <AccountWorkspace model={model} admin key={model.revision}/> : <LegacyPage html={model.html} />
          : <>
              <main id="view" className={model.page === "map" ? undefined : "container"}>
                {model.page === "home" ? <HomePage />
                  : model.page === "map" ? <MapPage />
                  : model.page === "mapart" ? <MapArtPage key={String(window.CM?.me?.()?.id)+model.tab} />
                  : model.page === "rules" ? <RulesPage html={model.html} />
                  : model.page === "account" && model.tab === "link" ? <><LegacyPage html={model.html} /><MinecraftLinkPage /></>
                  : model.page === "account" && window.CM?.me?.() ? <AccountWorkspace model={model} key={model.revision}/>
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
